package com.ambermodding.installer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One screen: the state of the loader with the next step as the main button, the device and the log. */
public class MainActivity extends Activity {
    private static final int PICK_ZIP = 1;
    private static final int NO_PROGRESS = -2, INDETERMINATE = -1;

    private enum Action { NONE, INSTALL, LAUNCH, REBOOT, REFRESH }

    private interface Task { void run() throws Exception; }

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final StringBuilder logText = new StringBuilder();
    private Installer installer;

    // State. The views are rebuilt from it after a rotation. UI thread only.
    private Installer.Status status;
    private Releases.Release release;
    private boolean checking, searching, working, rebootNeeded;
    private int progressValue = NO_PROGRESS;

    private View dotV, refreshB;
    private TextView titleV, detailsV, rootV, gameV, methodV, logV;
    private ScrollView logScroll;
    private ProgressBar progressV;
    private Button primaryB, secondaryB, fileB, uninstallB;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        installer = new Installer(this, line -> ui.post(() -> log(line)));
        bindViews();
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        bindViews();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh(release == null);  // also after the root manager's dialog or the game closes
    }

    @Override
    protected void onDestroy() {
        worker.shutdown();  // a running install finishes
        super.onDestroy();
    }

    // ------------------------------------------------------------------ views
    private void bindViews() {
        setContentView(R.layout.main);
        dotV = findViewById(R.id.dot);
        titleV = findViewById(R.id.title);
        detailsV = findViewById(R.id.details);
        progressV = findViewById(R.id.progress);
        primaryB = findViewById(R.id.primary);
        secondaryB = findViewById(R.id.secondary);
        fileB = findViewById(R.id.file);
        uninstallB = findViewById(R.id.uninstall);
        rootV = findViewById(R.id.root);
        gameV = findViewById(R.id.game);
        methodV = findViewById(R.id.method);
        logV = findViewById(R.id.log);
        logScroll = findViewById(R.id.log_scroll);
        refreshB = findViewById(R.id.refresh);

        refreshB.setOnClickListener(v -> refresh(true));
        fileB.setOnClickListener(v -> onPickFile());
        uninstallB.setOnClickListener(v -> onUninstall());
        showLog();
        show();
    }

    private void log(String line) {
        if (logText.length() > 0) logText.append('\n');
        logText.append(line);
        showLog();
    }

    private void showLog() {
        logV.setText(logText);
        logScroll.post(() -> logScroll.scrollTo(0, logV.getHeight()));
    }

    private void show() {
        showState();
        showDevice();

        boolean ready = status != null && !checking && !working;
        enable(refreshB, !checking && !searching && !working);
        enable(fileB, ready && canInstall());
        enable(uninstallB, ready);
        uninstallB.setVisibility(status != null && status.root && hasSomethingInstalled() ? View.VISIBLE : View.GONE);
        progressV.setVisibility(progressValue == NO_PROGRESS ? View.INVISIBLE : View.VISIBLE);
        progressV.setIndeterminate(progressValue == INDETERMINATE);
        if (progressValue >= 0) progressV.setProgress(progressValue);
    }

    private void showState() {
        Installer.Status st = status;
        if (st == null) {
            state(R.color.text_dim, R.string.state_checking, "", Action.NONE, Action.NONE);
        } else if (!st.root) {
            state(R.color.bad, R.string.state_no_root, getString(R.string.info_no_root), Action.REFRESH, Action.NONE);
        } else if (rebootNeeded || st.viaModule() && (st.modulePending || st.moduleRemoving)) {
            String info = st.moduleRemoving ? getString(R.string.inst_removing)
                    : st.moduleVersion != null ? getString(R.string.inst_pending, Installer.plainVersion(st.moduleVersion)) : "";
            state(R.color.amber, R.string.state_reboot, info, Action.REBOOT, Action.INSTALL);
        } else if (!st.game) {
            state(R.color.bad, R.string.state_no_game, getString(R.string.info_no_game), Action.REFRESH,
                    st.viaModule() ? Action.INSTALL : Action.NONE);
        } else if (st.moduleVersion != null && st.moduleDisabled) {
            state(R.color.amber, R.string.state_disabled,
                    getString(R.string.info_disabled, Installer.plainVersion(st.moduleVersion)), Action.LAUNCH, Action.INSTALL);
        } else if (!st.installed()) {
            boolean broken = st.directPatched || st.directLib;
            state(broken ? R.color.bad : R.color.text_dim, broken ? R.string.state_broken : R.string.state_none,
                    broken ? getString(R.string.info_broken) : latestInfo(),
                    release == null && !searching ? Action.REFRESH : Action.INSTALL, Action.LAUNCH);
        } else {
            showInstalled(st.installedVersion());
        }
    }

    private void showInstalled(String have) {
        String version = have == null ? getString(R.string.info_version_unknown) : getString(R.string.info_version, have);
        if (release != null && have != null && Installer.compareVersions(have, release.version()) < 0) {
            state(R.color.amber, R.string.state_update, getString(R.string.info_update, have, release.version()),
                    Action.INSTALL, Action.LAUNCH);
        } else {
            state(R.color.good, R.string.state_installed, version, Action.LAUNCH, Action.INSTALL);
        }
    }

    private String latestInfo() {
        if (release != null) return getString(R.string.info_latest, release.version());
        return getString(checking || searching ? R.string.info_searching : R.string.info_offline);
    }

    private void state(int color, int title, String details, Action primary, Action secondary) {
        dotV.setBackgroundTintList(ColorStateList.valueOf(getColor(color)));
        titleV.setText(title);
        detailsV.setText(details);
        detailsV.setVisibility(details.isEmpty() ? View.GONE : View.VISIBLE);
        bindAction(primaryB, primary);
        bindAction(secondaryB, secondary);
        if (working || primary == Action.NONE) {
            primaryB.setVisibility(View.VISIBLE);
            primaryB.setText(R.string.busy);
            enable(primaryB, false);
        }
    }

    private void bindAction(Button b, Action a) {
        boolean ready = !checking && !working;
        b.setVisibility(a == Action.NONE ? View.GONE : View.VISIBLE);
        switch (a) {
            case INSTALL:
                b.setText(installLabel());
                b.setOnClickListener(v -> onInstall());
                enable(b, ready && release != null && canInstall());
                break;
            case LAUNCH:
                b.setText(R.string.btn_launch);
                b.setOnClickListener(v -> onLaunch());
                enable(b, ready);
                break;
            case REBOOT:
                b.setText(R.string.btn_reboot);
                b.setOnClickListener(v -> onReboot());
                enable(b, ready);
                break;
            case REFRESH:
                b.setText(R.string.btn_refresh);
                b.setOnClickListener(v -> refresh(true));
                enable(b, ready && !searching);
                break;
            default:
                break;
        }
    }

    private String installLabel() {
        if (release == null) return getString(R.string.btn_install);
        String latest = release.version();
        if (!status.installed()) return getString(R.string.btn_install_v, latest);
        String have = status.installedVersion();
        int order = have == null ? -1 : Installer.compareVersions(have, latest);
        return getString(order < 0 ? R.string.btn_update_v : order > 0 ? R.string.btn_downgrade_v : R.string.btn_reinstall_v, latest);
    }

    private void showDevice() {
        Installer.Status st = status;
        if (st == null) return;
        value(rootV, getString(st.root ? R.string.yes : R.string.root_no), st.root ? R.color.good : R.color.bad);
        if (!st.game) value(gameV, getString(R.string.game_missing), R.color.bad);
        else if (st.gameVersion == Installer.GAME_VERSION) value(gameV, "2.0.29", R.color.good);
        else value(gameV, getString(R.string.game_other, st.gameVersion), R.color.bad);
        if (!st.root) value(methodV, getString(R.string.unknown), R.color.text_dim);
        else if (st.viaModule()) value(methodV, getString(R.string.method_module, managerName(st.manager)), R.color.text);
        else value(methodV, getString(st.manager != null ? R.string.method_direct_nozygisk : R.string.method_direct), R.color.text);
    }

    private static String managerName(Installer.Manager m) {
        switch (m) {
            case KERNELSU: return "KernelSU";
            case APATCH: return "APatch";
            default: return "Magisk";
        }
    }

    private void value(TextView v, String s, int color) {
        v.setText(s);
        v.setTextColor(getColor(color));
    }

    private static void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1f : 0.4f);
    }

    // ------------------------------------------------------------------ state
    private boolean canInstall() {
        return status.root && (status.game || status.viaModule());
    }

    private boolean hasSomethingInstalled() {
        return status.directPatched || status.directLib || status.moduleVersion != null && !status.moduleRemoving;
    }

    private void refresh(boolean findRelease) {
        if (checking || searching || working) return;
        checking = true;
        searching = findRelease;
        show();
        worker.execute(() -> {
            Installer.Status st = installer.status();
            ui.post(() -> {
                status = st;
                checking = false;
                show();
            });
            if (!findRelease) return;
            Releases.Release found = null;
            String error = null;
            try {
                found = Releases.latest();
            } catch (Exception e) {
                error = message(e);
            }
            Releases.Release r = found;
            String err = error;
            ui.post(() -> {
                searching = false;
                if (r != null) release = r;
                else log(getString(R.string.log_error, err));
                show();
            });
        });
    }

    /** Runs a change on the worker, then checks the device again. */
    private void work(boolean needsReboot, Task task) {
        working = true;
        progressValue = INDETERMINATE;
        show();
        worker.execute(() -> {
            String error = null;
            try {
                task.run();
            } catch (Exception e) {
                error = message(e);
            }
            String err = error;
            ui.post(() -> {
                if (err != null) log(getString(R.string.log_error, err));
                else if (needsReboot) rebootNeeded = true;
                working = false;
                progressValue = NO_PROGRESS;
                show();
                refresh(false);
            });
        });
    }

    private static String message(Exception e) {
        return e.getMessage() != null ? e.getMessage() : e.toString();
    }

    private void setProgress(long done, long total) {
        ui.post(() -> {
            if (!working) return;
            progressValue = total <= 0 || done >= total ? INDETERMINATE : (int) (done * 1000 / total);
            show();
        });
    }

    // ------------------------------------------------------------------ actions
    private void onInstall() {
        if (status.game && status.gameVersion != Installer.GAME_VERSION) {
            new AlertDialog.Builder(this)
                    .setMessage(getString(R.string.ask_other_version, status.gameVersion))
                    .setPositiveButton(R.string.continue_anyway, (d, w) -> download())
                    .setNegativeButton(android.R.string.cancel, null).show();
        } else {
            download();
        }
    }

    private void download() {
        Releases.Release r = release;
        log(getString(R.string.log_download, r.name));
        install(() -> Releases.download(r.assetUrl, cacheZip(), this::setProgress));
    }

    /** Installs the zip that `fetch` puts into the cache. */
    private void install(Task fetch) {
        Installer.Status st = status;
        File zip = cacheZip();
        work(st.viaModule(), () -> {
            try {
                fetch.run();
                installer.install(zip, st);
            } finally {
                zip.delete();
            }
        });
    }

    private File cacheZip() {
        return new File(getCacheDir(), "ArkModLoader-magisk.zip");
    }

    private void onPickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
        startActivityForResult(i, PICK_ZIP);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_ZIP || result != RESULT_OK || data == null || data.getData() == null) return;
        if (status == null || working) return;  // the process was restarted meanwhile
        Uri uri = data.getData();
        install(() -> {
            File zip = cacheZip();
            String version;
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(zip)) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            try {
                version = Installer.zipVersion(zip);
            } catch (Exception e) {
                throw new Exception(getString(R.string.log_bad_zip, message(e)));
            }
            ui.post(() -> log(getString(R.string.log_from_file, version)));
        });
    }

    private void onUninstall() {
        Installer.Status st = status;
        new AlertDialog.Builder(this)
                .setMessage(R.string.ask_uninstall)
                .setPositiveButton(R.string.btn_uninstall, (d, w) -> work(st.moduleVersion != null, () -> installer.uninstall(st)))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void onReboot() {
        new AlertDialog.Builder(this)
                .setMessage(R.string.ask_reboot)
                .setPositiveButton(R.string.btn_reboot, (d, w) -> worker.execute(() -> Root.run("reboot")))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void onLaunch() {
        Intent i = getPackageManager().getLaunchIntentForPackage(Installer.GAME);
        if (i != null) startActivity(i);
    }
}
