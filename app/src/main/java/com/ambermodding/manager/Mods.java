package com.ambermodding.manager;

import android.content.Context;

import org.json.JSONException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The game's ArkMods folder, changed as root. The loader ignores names that start with a dot and
 * picks up changed folders while the game runs; mods.ini is read when the game starts.
 */
final class Mods {
    private static final String FILES = "/sdcard/Android/data/" + Installer.GAME + "/files";
    private static final String DIR = FILES + "/ArkMods";
    private static final String INI = DIR + "/mods.ini";
    private static final int NO_GAME_FOLDER = 42, GAME_RUNS = 43;

    static final class GameRuns extends Exception {}

    private final Context ctx;

    Mods(Context ctx) { this.ctx = ctx; }

    // ------------------------------------------------------------------ list
    /** Installed mods by id. */
    Map<String, Mod> list() throws IOException {
        byte[] out = Root.output("cd " + DIR + " 2>/dev/null || exit 0\n"
                + "part() { if [ -f \"$1\" ]; then wc -c < \"$1\"; cat \"$1\"; else echo 0; fi; }\n"
                + "part mods.ini\n"
                + "for d in *; do [ -f \"$d/mod.json\" ] || continue\n"
                + "echo \"$d\"; part \"$d/mod.json\"; part \"$d/icon.png\"; done\n");
        if (out == null) throw new IOException(ctx.getString(R.string.err_no_root));
        Map<String, Mod> mods = new LinkedHashMap<>();
        if (out.length == 0) return mods;
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(out));
        Map<String, String> ini = parseIni(new String(part(in), StandardCharsets.UTF_8));
        for (String folder; (folder = line(in)) != null; ) {
            byte[] json = part(in), icon = part(in);
            Mod m;
            try {
                m = Mod.parse(json);
            } catch (JSONException e) {  // the loader names it by its folder too
                m = new Mod();
                m.id = m.name = folder;
                m.version = m.description = m.authors = m.loader = "";
                m.broken = true;
            }
            m.folder = folder;
            m.icon = icon;
            m.enabled = !"0".equals(ini.get(m.id));
            if (!mods.containsKey(m.id)) mods.put(m.id, m);
        }
        return mods;
    }

    private static String line(DataInputStream in) throws IOException {
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0 && c != '\n') s.write(c);
        return c < 0 && s.size() == 0 ? null : new String(s.toByteArray(), StandardCharsets.UTF_8);
    }

    private static byte[] part(DataInputStream in) throws IOException {
        String size = line(in);
        try {
            byte[] data = new byte[Integer.parseInt(String.valueOf(size).trim())];
            in.readFully(data);
            return data;
        } catch (NumberFormatException e) {
            throw new IOException("cannot read " + DIR);
        }
    }

    static Map<String, String> parseIni(String text) {
        Map<String, String> kv = new HashMap<>();
        for (String l : text.split("\n")) {
            int eq = l.indexOf('=');
            if (eq > 0 && !l.trim().startsWith("#")) kv.put(l.substring(0, eq).trim(), l.substring(eq + 1).trim());
        }
        return kv;
    }

    // ------------------------------------------------------------------ changes
    /** The running game keeps its own list and would write it over ours: it has to be closed. */
    void setEnabled(Mod mod, boolean on, boolean closeGame) throws IOException, GameRuns {
        if (closeGame) run("am force-stop " + Installer.GAME + "\n"
                + "for i in 1 2 3 4 5 6 7 8 9 10; do pidof " + Installer.GAME + " >/dev/null || break; sleep 0.2; done");
        byte[] old = Root.output("cat " + INI + " 2>/dev/null || true");
        String text = setIni(old == null ? "" : new String(old, StandardCharsets.UTF_8), mod.id, on ? "1" : "0");
        File f = new File(ctx.getCacheDir(), "mods.ini");
        Files.write(f, text.getBytes(StandardCharsets.UTF_8));
        Root.Result r = Root.run("pidof " + Installer.GAME + " >/dev/null && exit " + GAME_RUNS + "\n"
                + "cat " + Root.q(f.getPath()) + " > " + INI);
        f.delete();
        if (r.code == GAME_RUNS) throw new GameRuns();
        check(r);
    }

    static String setIni(String text, String key, String value) {
        StringBuilder out = new StringBuilder();
        boolean found = false;
        for (String l : text.split("\n")) {
            int eq = l.indexOf('=');
            if (eq > 0 && l.substring(0, eq).trim().equals(key)) {
                if (found) continue;
                found = true;
                l = key + " = " + value;
            }
            if (!l.isEmpty()) out.append(l).append('\n');
        }
        if (!found) out.append(key).append(" = ").append(value).append('\n');
        return out.toString();
    }

    /** Puts an unpacked mod in place of the installed one (null: new); its settings stay. */
    void install(File unpacked, Mod mod, Mod old) throws IOException {
        String to = Root.q(DIR + "/" + (old != null ? old.folder : mod.id));
        String tmp = Root.q(DIR + "/.new-" + mod.id), gone = Root.q(DIR + "/.old-" + mod.id);
        run("[ -d " + FILES + " ] || exit " + NO_GAME_FOLDER + "\n"
                + "set -e\n"
                + "mkdir -p " + DIR + "\n"
                + "rm -rf " + tmp + " " + gone + "\n"
                + "cp -r " + Root.q(unpacked.getPath()) + " " + tmp + "\n"
                + "if [ -e " + to + " ]; then\n"
                + "  for f in " + to + "/*.ini; do if [ -f \"$f\" ]; then cp \"$f\" " + tmp + "/; fi; done\n"
                + "  mv " + to + " " + gone + "\n"
                + "fi\n"
                + "mv " + tmp + " " + to + " || { [ -e " + gone + " ] && mv " + gone + " " + to + "; exit 1; }\n"
                + "rm -rf " + gone);
    }

    /** Moves the mod to .trash, like the MODS menu in the game. */
    void remove(Mod mod) throws IOException {
        String trash = DIR + "/.trash";
        run("mkdir -p " + trash + " && mv " + Root.q(DIR + "/" + mod.folder) + " "
                + Root.q(trash + "/" + mod.folder + "." + System.currentTimeMillis() / 1000));
    }

    private void run(String script) throws IOException { check(Root.run(script)); }

    private void check(Root.Result r) throws IOException {
        if (r.code == NO_GAME_FOLDER) throw new IOException(ctx.getString(R.string.err_no_folder));
        if (!r.ok()) throw new IOException(ctx.getString(R.string.err_copy, r.out));
    }
}
