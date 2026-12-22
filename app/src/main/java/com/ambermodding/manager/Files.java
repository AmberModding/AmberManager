package com.ambermodding.manager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class Files {
    private Files() {}

    static void mkdirs(File dir) throws IOException {
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
    }

    static void write(File f, byte[] data) throws IOException {
        mkdirs(f.getParentFile());
        try (OutputStream o = new FileOutputStream(f)) { o.write(data); }
    }

    static byte[] read(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) { return Root.readAll(in); }
    }

    /** With everything inside. */
    static void delete(File f) {
        File[] inside = f.listFiles();
        if (inside != null) for (File i : inside) delete(i);
        f.delete();
    }
}
