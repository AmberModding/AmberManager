package com.ambermodding.manager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** The newest ArkModLoader release on GitHub and its Magisk-module zip. */
final class Releases {
    static final String REPO = "Kapiushoni/ark-modloader";

    static final class Release {
        String tag, name, assetUrl;
        String version() { return Versions.plain(tag); }
    }

    private Releases() {}

    static Release latest() throws Exception {
        JSONObject j = new JSONObject(new String(
                Http.get("https://api.github.com/repos/" + REPO + "/releases/latest"), StandardCharsets.UTF_8));
        Release r = new Release();
        r.tag = j.optString("tag_name");
        r.name = j.optString("name", r.tag);
        JSONArray assets = j.optJSONArray("assets");
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            if (a.optString("name").endsWith("-magisk.zip")) {
                r.assetUrl = a.optString("browser_download_url");
            }
        }
        if (r.assetUrl == null) throw new IOException("the release " + r.tag + " has no -magisk.zip");
        return r;
    }
}
