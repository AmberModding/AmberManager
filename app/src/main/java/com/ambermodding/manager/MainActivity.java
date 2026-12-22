package com.ambermodding.manager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Three tabs over one shared state. Changes on the device run one after another on a worker; the
 * pages are rebuilt from the state after a rotation. Fields are used on the UI thread only.
 */
public class MainActivity extends Activity {
    interface Task { void run() throws Exception; }

    interface FileHandler { void open(Uri uri); }

    abstract static class Page {
        final MainActivity app;

        Page(MainActivity app) { this.app = app; }

        abstract int layout();

        abstract void bind(View root);

        abstract void show();
    }

    private static final int PICK_ZIP = 1, INDETERMINATE = -1;
    private static final int[] TABS = {R.id.tab_mods, R.id.tab_catalog, R.id.tab_loader};
    private static final int TAB_LOADER = 2;

    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService net = Executors.newFixedThreadPool(3);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    Installer installer;
    Mods mods;
    Icons icons;

    Installer.Status status;
    Map<String, Mod> installed = new LinkedHashMap<>();
    Releases.Release release;
    boolean checking, searching, working, rebootNeeded;

    LoaderPage loaderPage;
    CatalogPage catalogPage;
    private Page[] pages;
    private int tab;
    private FileHandler onFile;

    private String taskText = "";
    private int taskProgress = INDETERMINATE;
    private View taskV;
    private TextView taskTextV;
    private ProgressBar taskProgressV;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        installer = new Installer(this, line -> ui.post(() -> loaderPage.log(line)));
        mods = new Mods(this);
        icons = new Icons(ui, net);
        loaderPage = new LoaderPage(this);
        catalogPage = new CatalogPage(this);
        pages = new Page[]{new ModsPage(this), catalogPage, loaderPage};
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
        if (catalogPage.catalog == null) catalogPage.load();
    }

    @Override
    protected void onDestroy() {
        worker.shutdown();  // a running change finishes
        net.shutdown();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ views
    private void bindViews() {
        setContentView(R.layout.main);
        taskV = findViewById(R.id.task);
        taskTextV = findViewById(R.id.task_text);
        taskProgressV = findViewById(R.id.task_progress);
        for (int i = 0; i < TABS.length; i++) {
            int n = i;
            findViewById(TABS[i]).setOnClickListener(v -> open(n));
        }
        open(tab);
    }

    private void open(int n) {
        tab = n;
        for (int i = 0; i < TABS.length; i++) findViewById(TABS[i]).setSelected(i == n);
        ViewGroup frame = findViewById(R.id.page);
        frame.removeAllViews();
        pages[n].bind(getLayoutInflater().inflate(pages[n].layout(), frame));
        show();
    }

    void show() {
        if (isDestroyed()) return;
        pages[tab].show();
        taskV.setVisibility(working ? View.VISIBLE : View.GONE);
        taskTextV.setText(taskText);
        taskProgressV.setIndeterminate(taskProgress == INDETERMINATE);
        if (taskProgress >= 0) taskProgressV.setProgress(taskProgress);
    }

    static void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1f : 0.4f);
    }

    void message(String text) {
        if (isFinishing()) return;
        new AlertDialog.Builder(this).setMessage(text).setPositiveButton(android.R.string.ok, null).show();
    }

    static String text(Exception e) {
        return e.getMessage() != null ? e.getMessage() : e.toString();
    }

    // ------------------------------------------------------------------ state
    boolean ready() { return status != null && !checking && !working; }

    void refresh(boolean findRelease) {
        if (checking || working || isDestroyed()) return;
        boolean first = status == null;
        checking = true;
        boolean search = findRelease && !searching;
        searching |= findRelease;
        show();
        worker.execute(() -> {
            Installer.Status st = installer.status();
            Map<String, Mod> list = new LinkedHashMap<>();
            String error = null;
            try {
                if (st.root) list = mods.list();
            } catch (IOException e) {
                error = text(e);
            }
            Map<String, Mod> found = list;
            String err = error;
            ui.post(() -> {
                status = st;
                installed = found;
                checking = false;
                if (err != null) loaderPage.log(getString(R.string.log_error, err));
                if (first && !st.installed()) open(TAB_LOADER);
                else show();
            });
        });
        if (search) net.execute(this::findRelease);
    }

    private void findRelease() {
        Releases.Release found = null;
        String error = null;
        try {
            found = Releases.latest();
        } catch (Exception e) {
            error = text(e);
        }
        Releases.Release r = found;
        String err = error;
        ui.post(() -> {
            searching = false;
            if (r != null) release = r;
            else loaderPage.log(getString(R.string.log_error, err));
            show();
        });
    }

    /** Runs a change on the worker, then checks the device again. */
    void work(String text, boolean needsReboot, Task task) {
        if (working) return;
        working = true;
        taskText = text;
        taskProgress = INDETERMINATE;
        show();
        worker.execute(() -> {
            String error = null;
            try {
                task.run();
            } catch (Exception e) {
                error = text(e);
            }
            String err = error;
            ui.post(() -> {
                working = false;
                if (err != null) {
                    loaderPage.log(getString(R.string.log_error, err));
                    if (tab != TAB_LOADER) message(getString(R.string.log_error, err));
                } else if (needsReboot) {
                    rebootNeeded = true;
                }
                show();
                refresh(false);
            });
        });
    }

    /** What the running change is doing. */
    void step(String text) {
        ui.post(() -> {
            taskText = text;
            taskProgress = INDETERMINATE;
            show();
        });
    }

    void progress(long done, long total) {
        ui.post(() -> {
            taskProgress = total <= 0 || done >= total ? INDETERMINATE : (int) (done * 1000 / total);
            show();
        });
    }

    // ------------------------------------------------------------------ files
    void pickZip(FileHandler handler) {
        onFile = handler;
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
        if (status == null || working || onFile == null) return;  // the process was restarted meanwhile
        onFile.open(data.getData());
    }

    void copy(Uri from, File to) throws IOException {
        try (InputStream in = getContentResolver().openInputStream(from); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
    }
}
