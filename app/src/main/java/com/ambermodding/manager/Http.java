package com.ambermodding.manager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

final class Http {
    interface Progress { void update(long done, long total); }

    private Http() {}

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "AmberManager");
        if (c.getResponseCode() != 200) throw new IOException(c.getURL().getHost() + ": HTTP " + c.getResponseCode());
        return c;
    }

    static byte[] get(String url) throws IOException {
        return Root.readAll(open(url).getInputStream());
    }

    static void download(String url, File to, Progress p) throws IOException {
        download(url, to, -1, null, p);
    }

    /** Fails if the size (unless -1) or the SHA-256 (unless null) is different. */
    static void download(String url, File to, long size, String sha256, Progress p) throws IOException {
        HttpURLConnection c = open(url);
        long total = size >= 0 ? size : c.getContentLengthLong();
        MessageDigest hash;
        try {
            hash = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        long done = 0, shown = 0;
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) {
                done += n;
                if (size >= 0 && done > size) break;
                out.write(buf, 0, n);
                hash.update(buf, 0, n);
                if (done - shown > 128 * 1024) { p.update(done, total); shown = done; }
            }
        }
        p.update(done, total);
        StringBuilder hex = new StringBuilder();
        for (byte b : hash.digest()) hex.append(String.format("%02x", b));
        if (total >= 0 && done != total || sha256 != null && !sha256.equalsIgnoreCase(hex.toString())) {
            to.delete();
            throw new IOException("the download is damaged: " + new File(new URL(url).getPath()).getName());
        }
    }
}
