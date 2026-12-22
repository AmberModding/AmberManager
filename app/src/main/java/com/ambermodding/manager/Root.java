package com.ambermodding.manager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Shell commands as root (su from Magisk / KernelSU / APatch / the emulator). */
final class Root {
    private Root() {}

    static final class Result {
        final int code;
        final String out;
        Result(int code, String out) { this.code = code; this.out = out; }
        boolean ok() { return code == 0; }
    }

    /** Shell-quoted argument. */
    static String q(String s) { return "'" + s.replace("'", "'\\''") + "'"; }

    /** Runs a script in a root shell; stdout and stderr together. */
    static Result run(String script) {
        try {
            Process p = new ProcessBuilder("su").redirectErrorStream(true).start();
            OutputStream in = p.getOutputStream();
            in.write((script + "\nexit $?\n").getBytes(StandardCharsets.UTF_8));
            in.close();
            byte[] out = readAll(p.getInputStream());
            int code = p.waitFor();
            return new Result(code, new String(out, StandardCharsets.UTF_8).trim());
        } catch (IOException | InterruptedException e) {
            return new Result(-1, String.valueOf(e.getMessage()));
        }
    }

    /** The raw stdout of a script, or null if it failed. */
    static byte[] output(String script) {
        try {
            Process p = new ProcessBuilder("su").start();
            OutputStream in = p.getOutputStream();
            in.write(("exec 2>/dev/null\n" + script + "\nexit $?\n").getBytes(StandardCharsets.UTF_8));
            in.close();
            byte[] out = readAll(p.getInputStream());
            return p.waitFor() == 0 ? out : null;
        } catch (IOException | InterruptedException e) {
            return null;
        }
    }

    /** A file only root can read, or null. */
    static byte[] read(String path) { return output("cat " + q(path)); }

    static byte[] readAll(InputStream s) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        for (int n; (n = s.read(buf)) > 0; ) o.write(buf, 0, n);
        s.close();
        return o.toByteArray();
    }
}
