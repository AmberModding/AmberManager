package com.ambermodding.manager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** What the manager reads from a mod.json. */
final class Mod {
    String id, name, version, description, authors, loader;
    final Map<String, String> dependencies = new LinkedHashMap<>();

    // An installed mod.
    String folder;
    boolean enabled = true;
    boolean broken;  // unreadable mod.json
    byte[] icon;

    static boolean validId(String id) {
        return id.matches("[a-z0-9_-][a-z0-9._-]{0,63}");
    }

    static Mod parse(byte[] json) throws JSONException {
        String text = new String(json, StandardCharsets.UTF_8);
        JSONObject j = new JSONObject(text.startsWith("\ufeff") ? text.substring(1) : text);
        Mod m = new Mod();
        m.id = j.getString("id");
        m.version = j.getString("version");
        if (!validId(m.id)) throw new JSONException("mod.json: bad id");
        if (!Versions.valid(m.version)) throw new JSONException("mod.json: bad version");
        m.name = j.optString("name", m.id);
        m.description = j.optString("description");
        m.authors = authors(j);
        m.loader = j.optString("loader");
        dependencies(j, m.dependencies);
        return m;
    }

    static String authors(JSONObject j) {
        JSONArray list = j.optJSONArray("authors");
        if (list == null) return j.optString("authors");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < list.length(); i++) s.append(i > 0 ? ", " : "").append(list.optString(i));
        return s.toString();
    }

    static void dependencies(JSONObject j, Map<String, String> out) {
        JSONObject deps = j.optJSONObject("dependencies");
        if (deps == null) return;
        for (Iterator<String> it = deps.keys(); it.hasNext(); ) {
            String id = it.next();
            out.put(id, deps.optString(id));
        }
    }
}
