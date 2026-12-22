package com.ambermodding.manager;

import android.app.AlertDialog;
import android.net.Uri;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** The mods on the device. */
final class ModsPage extends ListPage<Mod> {
    ModsPage(MainActivity app) { super(app); }

    @Override void bind(View root) {
        super.bind(root);
        title.setText(R.string.tab_mods);
        extra.setImageResource(R.drawable.ic_add);
        extra.setContentDescription(app.getString(R.string.btn_file));
        extra.setOnClickListener(v -> app.pickZip(this::installFile));
        refresh.setOnClickListener(v -> {
            app.refresh(false);
            app.catalogPage.load();
        });
        emptyAction.setVisibility(View.GONE);
        all.setOnClickListener(v -> app.catalogPage.install(updates()));
    }

    @Override void show() {
        Installer.Status st = app.status;
        boolean ready = app.ready();
        MainActivity.enable(extra, ready && st.root);
        MainActivity.enable(refresh, ready);
        List<Mod> list = new ArrayList<>(app.installed.values());
        list.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        subtitle.setText(st == null ? app.getString(R.string.state_checking)
                : app.getResources().getQuantityString(R.plurals.mods, list.size(), list.size()));
        show(list, app.getString(st == null ? R.string.state_checking : st.root ? R.string.mods_none : R.string.info_no_root));
        int updates = updates().size();
        all.setVisibility(updates > 0 ? View.VISIBLE : View.GONE);
        all.setText(app.getString(R.string.btn_update_all, updates));
        MainActivity.enable(all, ready);
    }

    private List<String> updates() {
        List<String> ids = new ArrayList<>();
        if (app.catalogPage.catalog == null) return ids;
        Resolver r = app.catalogPage.resolver();
        for (String id : app.installed.keySet()) if (r.hasUpdate(id)) ids.add(id);
        return ids;
    }

    /** Without these two there is no MODS menu in the game. */
    private static boolean required(Mod m) { return m.id.equals("arkml.ui") || m.id.equals("arkml.modmenu"); }

    @Override void fill(Row row, Mod m) {
        String problem = problem(m);
        row.name.setText(m.name);
        row.info.setText(problem != null ? problem : m.version);
        row.info.setTextColor(app.getColor(problem != null ? R.color.bad : R.color.text_dim));
        row.description.setText(m.description);
        app.icons.show(row.icon, m.icon.length > 0 ? m.id + "@" + m.version + "/" + m.icon.length : null, () -> m.icon);
        row.toggle.setVisibility(required(m) ? View.GONE : View.VISIBLE);
        row.toggle.setOnCheckedChangeListener(null);
        row.toggle.setChecked(m.enabled);
        row.toggle.setContentDescription(m.name);
        MainActivity.enable(row.toggle, app.ready());
        row.toggle.setOnCheckedChangeListener((v, on) -> toggle(m, on, false));
        if (app.catalogPage.catalog != null && app.catalogPage.resolver().hasUpdate(m.id)) {
            row.action.setVisibility(View.VISIBLE);
            row.action.setText(R.string.btn_update);
            row.action.setOnClickListener(v -> app.catalogPage.install(Collections.singletonList(m.id)));
            MainActivity.enable(row.action, app.ready());
        } else {
            row.action.setVisibility(View.GONE);
        }
    }

    /** Why the loader will not start this mod, or null. */
    private String problem(Mod m) {
        if (m.broken) return app.getString(R.string.mod_broken);
        if (!m.enabled) return null;
        String loader = app.status.installedVersion();
        if (loader != null && !Versions.satisfies(loader, m.loader)) return app.getString(R.string.mod_needs_loader, m.loader);
        for (Map.Entry<String, String> d : m.dependencies.entrySet()) {
            Mod dep = app.installed.get(d.getKey());
            if (dep == null || dep.broken || !dep.enabled || !Versions.satisfies(dep.version, d.getValue()))
                return app.getString(R.string.mod_needs, (dep != null ? dep.name : d.getKey()) + " " + d.getValue());
        }
        return null;
    }

    private String dependents(Mod m) {
        List<String> names = new ArrayList<>();
        for (Mod o : app.installed.values()) if (o.enabled && o.dependencies.containsKey(m.id)) names.add(o.name);
        return TextUtils.join(", ", names);
    }

    @Override void open(Mod m) {
        AlertDialog.Builder d = new AlertDialog.Builder(app).setTitle(m.name)
                .setMessage(details(m.id, m.version, m.authors, m.description))
                .setPositiveButton(R.string.btn_close, null);
        if (app.ready() && !required(m)) d.setNegativeButton(R.string.btn_uninstall, (x, w) -> askRemove(m));
        d.show();
    }

    static String details(String id, String version, String authors, String description) {
        StringBuilder s = new StringBuilder(id).append(' ').append(version);
        if (!authors.isEmpty()) s.append('\n').append(authors);
        if (!description.isEmpty()) s.append("\n\n").append(description);
        return s.toString();
    }

    private void askRemove(Mod m) {
        String text = app.getString(R.string.ask_remove, m.name);
        String needed = dependents(m);
        if (!needed.isEmpty()) text += "\n\n" + app.getString(R.string.needed_by, needed);
        new AlertDialog.Builder(app).setMessage(text)
                .setPositiveButton(R.string.btn_uninstall, (x, w) ->
                        app.work(app.getString(R.string.task_removing, m.name), false, () -> app.mods.remove(m)))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void toggle(Mod m, boolean on, boolean closeGame) {
        app.work(app.getString(R.string.busy), false, () -> {
            try {
                app.mods.setEnabled(m, on, closeGame);
            } catch (Mods.GameRuns e) {
                app.ui.post(() -> askCloseGame(m, on));
            }
        });
    }

    private void askCloseGame(Mod m, boolean on) {
        if (app.isFinishing()) return;
        new AlertDialog.Builder(app).setMessage(R.string.ask_close_game)
                .setPositiveButton(R.string.btn_close_game, (x, w) -> whenReady(() -> toggle(m, on, true)))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    /** The list is read again after every change: wait for it. */
    private void whenReady(Runnable r) {
        if (app.ready()) r.run();
        else if (!app.isDestroyed()) app.ui.postDelayed(() -> whenReady(r), 100);
    }

    private void installFile(Uri uri) {
        app.work(app.getString(R.string.busy), false, () -> {
            File zip = new File(app.getCacheDir(), "mod.zip"), dir = new File(app.getCacheDir(), "mod");
            try {
                app.copy(uri, zip);
                Mod m;
                try {
                    m = ModPackage.unpack(zip, dir);
                } catch (Exception e) {
                    throw new Exception(app.getString(R.string.err_package, MainActivity.text(e)));
                }
                app.step(app.getString(R.string.task_installing, m.name));
                app.mods.install(dir, m, app.mods.list().get(m.id));
                app.ui.post(() -> Toast.makeText(app, app.getString(R.string.installed, m.name + " " + m.version), Toast.LENGTH_SHORT).show());
            } finally {
                zip.delete();
                Files.delete(dir);
            }
        });
    }
}
