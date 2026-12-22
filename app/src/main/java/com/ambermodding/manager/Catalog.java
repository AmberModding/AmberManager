package com.ambermodding.manager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The mods of a server (AmberServer, docs/api.md). */
final class Catalog {
    static final class Entry {
        String id, name, description, authors, icon;
        final List<Version> versions = new ArrayList<>();  // newest first
    }

    static final class Version {
        String id, name, version, loader, sha256, url;
        long size;
        final Map<String, String> dependencies = new LinkedHashMap<>();
    }

    String name;
    final Map<String, Entry> mods = new LinkedHashMap<>();

    /** The address as typed -> the server's base address: "mods.example.com/" -> "https://mods.example.com". */
    static String normalize(String server) {
        String s = server.trim();
        if (s.isEmpty()) return "";
        if (!s.contains("://")) s = "https://" + s;
        if (s.endsWith("/v1/mods.json")) s = s.substring(0, s.length() - "/v1/mods.json".length());
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    static Catalog load(String server) throws IOException, JSONException {
        URL base = new URL(server + "/v1/mods.json");
        return parse(base, new String(Http.get(base.toString()), StandardCharsets.UTF_8));
    }

    static Catalog parse(URL base, String json) throws IOException, JSONException {
        JSONObject root = new JSONObject(json);
        Catalog c = new Catalog();
        c.name = root.optString("name", base.getHost());
        JSONArray mods = root.getJSONArray("mods");
        for (int i = 0; i < mods.length(); i++) {
            JSONObject j = mods.getJSONObject(i);
            Entry e = new Entry();
            e.id = j.getString("id");
            if (!Mod.validId(e.id)) continue;
            e.name = j.optString("name", e.id);
            e.description = j.optString("description");
            e.authors = Mod.authors(j);
            if (j.has("icon")) e.icon = resolve(base, j.getString("icon"));
            JSONArray versions = j.getJSONArray("versions");
            for (int k = 0; k < versions.length(); k++) e.versions.add(version(base, e, versions.getJSONObject(k)));
            e.versions.sort((a, b) -> Versions.compare(b.version, a.version));
            if (!e.versions.isEmpty()) c.mods.put(e.id, e);
        }
        return c;
    }

    private static Version version(URL base, Entry e, JSONObject j) throws IOException, JSONException {
        Version v = new Version();
        v.id = e.id;
        v.name = e.name;
        v.version = j.getString("version");
        v.loader = j.optString("loader");
        v.size = j.getLong("size");
        v.sha256 = j.getString("sha256");
        v.url = resolve(base, j.getString("url"));
        Mod.dependencies(j, v.dependencies);
        return v;
    }

    /** An https catalog must not lead to plain http. */
    private static String resolve(URL base, String url) throws IOException {
        URL u = new URL(base, url);
        boolean https = u.getProtocol().equals("https");
        if (!https && !(u.getProtocol().equals("http") && base.getProtocol().equals("http")))
            throw new IOException("insecure address in the catalog: " + u);
        return u.toString();
    }
}
