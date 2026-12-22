package com.ambermodding.manager;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The mods of the server. */
final class CatalogPage extends ListPage<Catalog.Entry> {
    Catalog catalog;
    private final SharedPreferences prefs;
    private String error;
    private boolean loading;
    private int request;  // the answer of an older one is dropped
    private String query = "";

    CatalogPage(MainActivity app) {
        super(app);
        prefs = app.getSharedPreferences("settings", 0);
    }

    private String server() { return prefs.getString("server", ""); }

    Resolver resolver() {
        return new Resolver(catalog, app.installed, app.status == null ? null : app.status.installedVersion());
    }

    @Override void bind(View root) {
        super.bind(root);
        title.setText(R.string.tab_catalog);
        extra.setImageResource(R.drawable.ic_server);
        extra.setContentDescription(app.getString(R.string.btn_server));
        extra.setOnClickListener(v -> askServer(server()));
        refresh.setOnClickListener(v -> load());
        emptyAction.setText(R.string.btn_server);
        emptyAction.setOnClickListener(v -> askServer(server()));
        all.setVisibility(View.GONE);
        search.setText(query);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override public void afterTextChanged(Editable s) {
                query = s.toString();
                show();
            }
        });
    }

    @Override void show() {
        MainActivity.enable(refresh, !loading && !server().isEmpty());
        search.setVisibility(catalog != null && !catalog.mods.isEmpty() ? View.VISIBLE : View.GONE);
        emptyAction.setVisibility(server().isEmpty() || error != null ? View.VISIBLE : View.GONE);
        String q = query.trim().toLowerCase(Locale.getDefault());
        List<Catalog.Entry> found = new ArrayList<>();
        if (catalog != null)
            for (Catalog.Entry e : catalog.mods.values())
                if ((e.name + "\n" + e.id + "\n" + e.authors + "\n" + e.description).toLowerCase(Locale.getDefault()).contains(q)) found.add(e);
        found.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        subtitle.setText(catalog != null ? catalog.name : server().isEmpty() ? app.getString(R.string.server_none) : server());
        show(found, server().isEmpty() ? app.getString(R.string.server_hint)
                : loading ? app.getString(R.string.catalog_loading)
                : error != null ? app.getString(R.string.catalog_error, error)
                : app.getString(q.isEmpty() ? R.string.catalog_empty : R.string.catalog_not_found));
    }

    void load() {
        String server = server();
        if (server.isEmpty()) return;
        int me = ++request;
        loading = true;
        error = null;
        app.show();
        app.net.execute(() -> {
            Catalog got = null;
            String err = null;
            try {
                got = Catalog.load(server);
            } catch (Exception e) {
                err = MainActivity.text(e);
            }
            Catalog c = got;
            String failed = err;
            app.ui.post(() -> {
                if (me != request) return;
                loading = false;
                error = failed;
                if (c != null) catalog = c;
                app.show();
            });
        });
    }

    // ------------------------------------------------------------------ server
    private void askServer(String text) {
        EditText edit = new EditText(app);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        edit.setHint(R.string.server_example);
        edit.setSingleLine();
        edit.setText(text);
        FrameLayout box = new FrameLayout(app);
        int pad = Math.round(20 * app.getResources().getDisplayMetrics().density);
        box.setPadding(pad, 0, pad, 0);
        box.addView(edit);
        AlertDialog dialog = new AlertDialog.Builder(app).setTitle(R.string.btn_server).setMessage(R.string.server_trust).setView(box)
                .setPositiveButton(R.string.btn_save, (d, w) -> checkServer(edit.getText().toString()))
                .setNegativeButton(android.R.string.cancel, null).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        edit.requestFocus();
        edit.setSelection(edit.length());
    }

    private void checkServer(String typed) {
        String server = Catalog.normalize(typed);
        try {
            if (!server.isEmpty()) {
                URL u = new URL(server);
                if (!u.getProtocol().matches("https?") || u.getHost().isEmpty()) throw new MalformedURLException();
                if (u.getProtocol().equals("http")) {
                    new AlertDialog.Builder(app).setMessage(R.string.server_insecure)
                            .setPositiveButton(R.string.btn_use_anyway, (d, w) -> setServer(server))
                            .setNegativeButton(android.R.string.cancel, null).show();
                    return;
                }
            }
            setServer(server);
        } catch (MalformedURLException e) {
            app.message(app.getString(R.string.server_bad, typed));
        }
    }

    private void setServer(String server) {
        prefs.edit().putString("server", server).apply();
        request++;
        catalog = null;
        error = null;
        loading = false;
        app.show();
        load();
    }

    // ------------------------------------------------------------------ mods
    @Override void fill(Row row, Catalog.Entry e) {
        Resolver r = resolver();
        Mod have = app.installed.get(e.id);
        Catalog.Version v = r.newest(e.id);
        boolean update = r.hasUpdate(e.id);
        row.name.setText(e.name);
        row.info.setTextColor(app.getColor(R.color.text_dim));
        row.info.setText(v == null ? app.getString(R.string.mod_needs_loader, e.versions.get(0).loader)
                : update ? have.version + " → " + v.version : v.version);
        row.description.setText(e.description);
        app.icons.show(row.icon, e.icon, () -> Http.get(e.icon));
        row.toggle.setVisibility(View.GONE);
        row.action.setVisibility(View.VISIBLE);
        row.action.setText(have == null ? R.string.btn_install : update ? R.string.btn_update : R.string.state_installed);
        row.action.setOnClickListener(x -> install(Collections.singletonList(e.id)));
        MainActivity.enable(row.action, app.ready() && app.status.root && v != null && (have == null || update));
    }

    @Override void open(Catalog.Entry e) {
        Resolver r = resolver();
        Catalog.Version v = r.newest(e.id);
        boolean installed = app.installed.containsKey(e.id);
        AlertDialog.Builder d = new AlertDialog.Builder(app).setTitle(e.name)
                .setMessage(ModsPage.details(e.id, (v != null ? v : e.versions.get(0)).version, e.authors, e.description))
                .setNegativeButton(R.string.btn_close, null);
        if (app.ready() && app.status.root && v != null && (!installed || r.hasUpdate(e.id)))
            d.setPositiveButton(installed ? R.string.btn_update : R.string.btn_install, (x, w) -> install(Collections.singletonList(e.id)));
        d.show();
    }

    /** Installs or updates mods of the catalog and what they need. */
    void install(List<String> ids) {
        if (!app.ready()) return;
        List<Catalog.Version> plan;
        try {
            plan = resolver().plan(ids);
        } catch (Resolver.Unresolved e) {
            app.message(app.getString(R.string.err_dependency, e.id + (e.range.isEmpty() ? "" : " " + e.range)));
            return;
        }
        List<String> extra = new ArrayList<>();
        for (Catalog.Version v : plan) if (!ids.contains(v.id)) extra.add(v.name + " " + v.version);
        if (extra.isEmpty()) {
            install(plan, app.installed);
            return;
        }
        new AlertDialog.Builder(app).setMessage(app.getString(R.string.ask_dependencies, TextUtils.join("\n", extra)))
                .setPositiveButton(R.string.btn_install, (d, w) -> install(plan, app.installed))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    /** Nothing on the device changes until every package is downloaded and checked. */
    private void install(List<Catalog.Version> plan, Map<String, Mod> installed) {
        app.work(app.getString(R.string.busy), false, () -> {
            File zip = new File(app.getCacheDir(), "mod.zip"), dir = new File(app.getCacheDir(), "mods");
            Map<Mod, File> ready = new LinkedHashMap<>();
            List<String> names = new ArrayList<>();
            try {
                for (Catalog.Version v : plan) {
                    app.step(app.getString(R.string.log_download, v.name + " " + v.version));
                    Http.download(v.url, zip, v.size, v.sha256, app::progress);
                    File to = new File(dir, v.id);
                    Mod m = ModPackage.unpack(zip, to);
                    if (!m.id.equals(v.id) || !m.version.equals(v.version))
                        throw new IOException(app.getString(R.string.err_package, m.id + " " + m.version));
                    ready.put(m, to);
                    names.add(v.name + " " + v.version);
                }
                for (Map.Entry<Mod, File> e : ready.entrySet()) {
                    app.step(app.getString(R.string.task_installing, e.getKey().name));
                    app.mods.install(e.getValue(), e.getKey(), installed.get(e.getKey().id));
                }
                app.ui.post(() -> Toast.makeText(app, app.getString(R.string.installed, TextUtils.join(", ", names)), Toast.LENGTH_SHORT).show());
            } finally {
                zip.delete();
                Files.delete(dir);
            }
        });
    }
}
