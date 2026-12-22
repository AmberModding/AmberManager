package com.ambermodding.manager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** A mod zip (AmberServer, docs/package.md). */
final class ModPackage {
    private static final int MAX_FILES = 2000;
    private static final long MAX_UNPACKED = 2L << 30;

    private ModPackage() {}

    /** Unpacks the zip into an empty folder and returns its manifest. */
    static Mod unpack(File zip, File dir) throws Exception {
        Files.delete(dir);
        try (ZipFile z = new ZipFile(zip)) {
            ZipEntry manifest = z.getEntry("mod.json");
            if (manifest == null) throw new IOException("mod.json missing");
            Mod mod = Mod.parse(Root.readAll(z.getInputStream(manifest)));
            long left = MAX_UNPACKED;
            int files = 0;
            byte[] buf = new byte[65536];
            for (Enumeration<? extends ZipEntry> all = z.entries(); all.hasMoreElements(); ) {
                ZipEntry e = all.nextElement();
                checkPath(e.getName());
                if (e.isDirectory()) continue;
                if (++files > MAX_FILES) throw new IOException("too many files");
                File to = new File(dir, e.getName());
                Files.mkdirs(to.getParentFile());
                try (InputStream in = z.getInputStream(e); OutputStream out = new FileOutputStream(to)) {
                    for (int n; (n = in.read(buf)) > 0; ) {
                        if ((left -= n) < 0) throw new IOException("too large");
                        out.write(buf, 0, n);
                    }
                }
            }
            return mod;
        }
    }

    static void checkPath(String path) throws IOException {
        String p = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        if (p.indexOf('\\') >= 0 || p.indexOf(':') >= 0) throw new IOException("bad path " + path);
        for (String part : p.split("/", -1))
            if (part.isEmpty() || part.equals(".") || part.equals("..")) throw new IOException("bad path " + path);
        if (p.indexOf('/') < 0 && p.toLowerCase(Locale.ROOT).endsWith(".ini"))
            throw new IOException(path + ": settings cannot be part of a package");
    }
}
