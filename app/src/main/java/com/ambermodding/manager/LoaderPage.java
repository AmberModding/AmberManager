package com.ambermodding.manager;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.view.View;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;

/** The state of the loader with the next step as the main button, the device and the log. */
final class LoaderPage extends MainActivity.Page {
    private enum Action { NONE, INSTALL, LAUNCH, REBOOT, REFRESH }

    private final StringBuilder logText = new StringBuilder();

    private View dotV, refreshB;
    private TextView titleV, detailsV, rootV, gameV, methodV, logV;
    private ScrollView logScroll;
    private Button primaryB, secondaryB, fileB, uninstallB;

    LoaderPage(MainActivity app) { super(app); }

    @Override int layout() { return R.layout.page_loader; }

    // ------------------------------------------------------------------ views
    @Override void bind(View root) {
        dotV = root.findViewById(R.id.dot);
        titleV = root.findViewById(R.id.title);
        detailsV = root.findViewById(R.id.details);
        primaryB = root.findViewById(R.id.primary);
        secondaryB = root.findViewById(R.id.secondary);
        fileB = root.findViewById(R.id.file);
        uninstallB = root.findViewById(R.id.uninstall);
        rootV = root.findViewById(R.id.root);
        gameV = root.findViewById(R.id.game);
        methodV = root.findViewById(R.id.method);
        logV = root.findViewById(R.id.log);
        logScroll = root.findViewById(R.id.log_scroll);
        refreshB = root.findViewById(R.id.refresh);

        refreshB.setOnClickListener(v -> app.refresh(true));
        fileB.setOnClickListener(v -> app.pickZip(this::installFile));
        uninstallB.setOnClickListener(v -> onUninstall());
        showLog();
    }

    void log(String line) {
        if (logText.length() > 0) logText.append('\n');
        logText.append(line);
        showLog();
    }

    private void showLog() {
        if (logV == null) return;
        logV.setText(logText);
        logScroll.post(() -> logScroll.scrollTo(0, logV.getHeight()));
    }

    private String getString(int id, Object... args) { return app.getString(id, args); }

    @Override void show() {
        Installer.Status status = app.status;
        showState();
        showDevice();

        MainActivity.enable(refreshB, !app.checking && !app.searching && !app.working);
        MainActivity.enable(fileB, app.ready() && canInstall());
        MainActivity.enable(uninstallB, app.ready());
        uninstallB.setVisibility(status != null && status.root && hasSomethingInstalled() ? View.VISIBLE : View.GONE);
    }

    private void showState() {
        Installer.Status st = app.status;
        if (st == null) {
            state(R.color.text_dim, R.string.state_checking, "", Action.NONE, Action.NONE);
        } else if (!st.root) {
            state(R.color.bad, R.string.state_no_root, getString(R.string.info_no_root), Action.REFRESH, Action.NONE);
        } else if (app.rebootNeeded || st.viaModule() && (st.modulePending || st.moduleRemoving)) {
            String info = st.moduleRemoving ? getString(R.string.inst_removing)
                    : st.moduleVersion != null ? getString(R.string.inst_pending, Versions.plain(st.moduleVersion)) : "";
            state(R.color.amber, R.string.state_reboot, info, Action.REBOOT, Action.INSTALL);
        } else if (!st.game) {
            state(R.color.bad, R.string.state_no_game, getString(R.string.info_no_game), Action.REFRESH,
                    st.viaModule() ? Action.INSTALL : Action.NONE);
        } else if (st.moduleVersion != null && st.moduleDisabled) {
            state(R.color.amber, R.string.state_disabled,
                    getString(R.string.info_disabled, Versions.plain(st.moduleVersion)), Action.LAUNCH, Action.INSTALL);
        } else if (!st.installed()) {
            boolean broken = st.directPatched || st.directLib;
            state(broken ? R.color.bad : R.color.text_dim, broken ? R.string.state_broken : R.string.state_none,
                    broken ? getString(R.string.info_broken) : latestInfo(),
                    app.release == null && !app.searching ? Action.REFRESH : Action.INSTALL, Action.LAUNCH);
        } else {
            showInstalled(st.installedVersion());
        }
    }

    private void showInstalled(String have) {
        String version = have == null ? getString(R.string.info_version_unknown) : getString(R.string.info_version, have);
        if (app.release != null && have != null && Versions.compare(have, app.release.version()) < 0) {
            state(R.color.amber, R.string.state_update, getString(R.string.info_update, have, app.release.version()),
                    Action.INSTALL, Action.LAUNCH);
        } else {
            state(R.color.good, R.string.state_installed, version, Action.LAUNCH, Action.INSTALL);
        }
    }

    private String latestInfo() {
        if (app.release != null) return getString(R.string.info_latest, app.release.version());
        return getString(app.checking || app.searching ? R.string.info_searching : R.string.info_offline);
    }

    private void state(int color, int title, String details, Action primary, Action secondary) {
        dotV.setBackgroundTintList(ColorStateList.valueOf(app.getColor(color)));
        titleV.setText(title);
        detailsV.setText(details);
        detailsV.setVisibility(details.isEmpty() ? View.GONE : View.VISIBLE);
        bindAction(primaryB, primary);
        bindAction(secondaryB, secondary);
        if (app.working || primary == Action.NONE) {
            primaryB.setVisibility(View.VISIBLE);
            primaryB.setText(R.string.busy);
            MainActivity.enable(primaryB, false);
        }
    }

    private void bindAction(Button b, Action a) {
        boolean ready = !app.checking && !app.working;
        b.setVisibility(a == Action.NONE ? View.GONE : View.VISIBLE);
        switch (a) {
            case INSTALL:
                b.setText(installLabel());
                b.setOnClickListener(v -> onInstall());
                MainActivity.enable(b, ready && app.release != null && canInstall());
                break;
            case LAUNCH:
                b.setText(R.string.btn_launch);
                b.setOnClickListener(v -> onLaunch());
                MainActivity.enable(b, ready);
                break;
            case REBOOT:
                b.setText(R.string.btn_reboot);
                b.setOnClickListener(v -> onReboot());
                MainActivity.enable(b, ready);
                break;
            case REFRESH:
                b.setText(R.string.btn_refresh);
                b.setOnClickListener(v -> app.refresh(true));
                MainActivity.enable(b, ready && !app.searching);
                break;
            default:
                break;
        }
    }

    private String installLabel() {
        if (app.release == null) return getString(R.string.btn_install);
        String latest = app.release.version();
        if (!app.status.installed()) return getString(R.string.btn_install_v, latest);
        String have = app.status.installedVersion();
        int order = have == null ? -1 : Versions.compare(have, latest);
        return getString(order < 0 ? R.string.btn_update_v : order > 0 ? R.string.btn_downgrade_v : R.string.btn_reinstall_v, latest);
    }

    private void showDevice() {
        Installer.Status st = app.status;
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
        v.setTextColor(app.getColor(color));
    }

    // ------------------------------------------------------------------ state
    private boolean canInstall() {
        return app.status.root && (app.status.game || app.status.viaModule());
    }

    private boolean hasSomethingInstalled() {
        return app.status.directPatched || app.status.directLib || app.status.moduleVersion != null && !app.status.moduleRemoving;
    }

    // ------------------------------------------------------------------ actions
    private void onInstall() {
        if (app.status.game && app.status.gameVersion != Installer.GAME_VERSION) {
            new AlertDialog.Builder(app)
                    .setMessage(getString(R.string.ask_other_version, app.status.gameVersion))
                    .setPositiveButton(R.string.continue_anyway, (d, w) -> download())
                    .setNegativeButton(android.R.string.cancel, null).show();
        } else {
            download();
        }
    }

    private void download() {
        Releases.Release r = app.release;
        log(getString(R.string.log_download, r.name));
        install(getString(R.string.log_download, r.name), () -> Http.download(r.assetUrl, cacheZip(), app::progress));
    }

    /** Installs the zip that `fetch` puts into the cache. */
    private void install(String text, MainActivity.Task fetch) {
        Installer.Status st = app.status;
        File zip = cacheZip();
        app.work(text, st.viaModule(), () -> {
            try {
                fetch.run();
                app.step(getString(R.string.busy));
                app.installer.install(zip, st);
            } finally {
                zip.delete();
            }
        });
    }

    private File cacheZip() { return new File(app.getCacheDir(), "ArkModLoader-magisk.zip"); }

    private void installFile(Uri uri) {
        install(getString(R.string.busy), () -> {
            app.copy(uri, cacheZip());
            String version;
            try {
                version = Installer.zipVersion(cacheZip());
            } catch (Exception e) {
                throw new Exception(getString(R.string.log_bad_zip, MainActivity.text(e)));
            }
            app.ui.post(() -> log(getString(R.string.log_from_file, version)));
        });
    }

    private void onUninstall() {
        Installer.Status st = app.status;
        new AlertDialog.Builder(app)
                .setMessage(R.string.ask_uninstall)
                .setPositiveButton(R.string.btn_uninstall, (d, w) ->
                        app.work(getString(R.string.busy), st.moduleVersion != null, () -> app.installer.uninstall(st)))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void onReboot() {
        new AlertDialog.Builder(app)
                .setMessage(R.string.ask_reboot)
                .setPositiveButton(R.string.btn_reboot, (d, w) -> app.net.execute(() -> Root.run("reboot")))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void onLaunch() {
        Intent i = app.getPackageManager().getLaunchIntentForPackage(Installer.GAME);
        if (i != null) app.startActivity(i);
    }
}
