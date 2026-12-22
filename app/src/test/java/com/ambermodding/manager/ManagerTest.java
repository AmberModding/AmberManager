package com.ambermodding.manager;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ManagerTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    // ------------------------------------------------------------------ versions
    @Test public void versionOrder() {
        assertTrue(Versions.compare("1.10.0", "1.9.2") > 0);
        assertEquals(0, Versions.compare("v1.2", "1.2.0"));
        assertTrue(Versions.compare("junk", "0.0.1") < 0);
    }

    @Test public void versionRanges() {
        String[] yes = {"1.2.3 *", "1.2.3 >=1.2", "1.2.3 1.2", "1.2.3 =1.2.3", "1.2.3 ^1.1", "1.9.0 ^1", "0.3.5 ^0.3",
                "0.5.0 ^0", "1.2.9 ~1.2.3", "1.5.0 >=1.2 <2", "1.2.3", "1.2.3-beta >=1.2.3"};
        String[] no = {"1.2.3 ^1.3", "2.0.0 ^1.1", "0.4.0 ^0.3", "0.0.4 ^0.0.3", "1.3.0 ~1.2.3", "2.0.0 >=1.2 <2", "1.2.3 1.2.4", "1.2.3 >>1"};
        for (String s : yes) assertTrue(s, Versions.satisfies(s.split(" ", 2)[0], s.contains(" ") ? s.split(" ", 2)[1] : ""));
        for (String s : no) assertFalse(s, Versions.satisfies(s.split(" ", 2)[0], s.split(" ", 2)[1]));
    }

    // ------------------------------------------------------------------ catalog
    private static String version(String v, String loader, String deps) {
        return "{\"version\":\"" + v + "\",\"loader\":\"" + loader + "\",\"dependencies\":{" + deps + "},\"size\":1,\"sha256\":\"00\",\"url\":\"mods/x/" + v + ".zip\"}";
    }

    private static String entry(String id, String... versions) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + id + "\",\"authors\":[\"a\",\"b\"],\"icon\":\"mods/x/icon.png?v=1\",\"versions\":[" + String.join(",", versions) + "]}";
    }

    private static Catalog catalog(String... entries) throws Exception {
        return Catalog.parse(new URL("https://h/sub/v1/mods.json"), "{\"name\":\"T\",\"mods\":[" + String.join(",", entries) + "]}");
    }

    private static Map<String, Mod> installed(String... jsons) throws Exception {
        Map<String, Mod> out = new HashMap<>();
        for (String j : jsons) {
            Mod m = Mod.parse(j.getBytes(StandardCharsets.UTF_8));
            out.put(m.id, m);
        }
        return out;
    }

    private static String plan(Catalog c, Map<String, Mod> have, String loader, String... ids) throws Exception {
        List<Catalog.Version> plan = new Resolver(c, have, loader).plan(Arrays.asList(ids));
        return plan.stream().map(v -> v.id + " " + v.version).collect(Collectors.joining(", "));
    }

    @Test public void catalogAddresses() throws Exception {
        assertEquals("https://mods.example.com", Catalog.normalize(" mods.example.com/ "));
        assertEquals("http://h:8080/a", Catalog.normalize("http://h:8080/a/v1/mods.json"));
        Catalog.Entry e = catalog(entry("x", version("1.0.0", "", ""))).mods.get("x");
        assertEquals("https://h/sub/v1/mods/x/1.0.0.zip", e.versions.get(0).url);
        assertEquals("https://h/sub/v1/mods/x/icon.png?v=1", e.icon);
        assertEquals("a, b", e.authors);
        for (String bad : new String[]{"http://h/x.zip", "file:///data/x.zip"})
            assertThrows(IOException.class, () -> catalog(entry("x", version("1.0.0", "", "").replace("mods/x/1.0.0.zip", bad))));
        assertTrue(catalog(entry("..", version("1.0.0", "", ""))).mods.isEmpty());
    }

    @Test public void plans() throws Exception {
        Catalog c = catalog(
                entry("ui", version("2.0.0", ">=1.0", ""), version("1.3.0", ">=1.0", ""), version("1.1.0", ">=1.0", "")),
                entry("rates", version("1.1.0", ">=9", ""), version("1.0.0", ">=1.0", "\"ui\":\"^1.2\"")),
                entry("loop1", version("1.0.0", "", "\"loop2\":\"*\"")), entry("loop2", version("1.0.0", "", "\"loop1\":\"*\"")),
                entry("lost", version("1.0.0", "", "\"nowhere\":\"^1\"")));
        Map<String, Mod> none = installed();
        assertEquals("ui 1.3.0, rates 1.0.0", plan(c, none, "1.3.0", "rates"));
        assertEquals("rates 1.1.0", plan(c, none, null, "rates"));
        assertEquals("loop2 1.0.0, loop1 1.0.0", plan(c, none, "1.3.0", "loop1"));
        Resolver.Unresolved e = assertThrows(Resolver.Unresolved.class, () -> plan(c, none, "1.3.0", "lost"));
        assertEquals("nowhere ^1", e.getMessage());

        String rates = "{\"id\":\"rates\",\"version\":\"1.0.0\",\"dependencies\":{\"ui\":\"^1.1\"}}";
        assertEquals("rates 1.0.0", plan(c, installed("{\"id\":\"ui\",\"version\":\"1.2.5\"}"), "1.3.0", "rates"));
        assertEquals("ui 1.3.0, rates 1.0.0", plan(c, installed("{\"id\":\"ui\",\"version\":\"1.1.0\"}"), "1.3.0", "rates"));
        // An update must not break a mod that needs ui 1.x.
        Resolver r = new Resolver(c, installed("{\"id\":\"ui\",\"version\":\"1.1.0\"}", rates), "1.3.0");
        assertTrue(r.hasUpdate("ui"));
        assertEquals("1.3.0", r.newest("ui").version);
        assertFalse(r.hasUpdate("rates"));
        assertNull(r.newest("nowhere"));
    }

    // ------------------------------------------------------------------ files
    private File zip(String... files) throws IOException {
        File f = tmp.newFile();
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            for (int i = 0; i < files.length; i += 2) {
                z.putNextEntry(new ZipEntry(files[i]));
                z.write(files[i + 1].getBytes(StandardCharsets.UTF_8));
            }
        }
        return f;
    }

    @Test public void unpacks() throws Exception {
        File dir = new File(tmp.getRoot(), "out");
        Mod m = ModPackage.unpack(zip("mod.json", "\ufeff{\"id\":\"a\",\"version\":\"1.0.0\",\"authors\":\"me\"}", "lang/ru.txt", "x"), dir);
        assertEquals("a me", m.id + " " + m.authors);
        assertEquals("x", new String(Files.read(new File(dir, "lang/ru.txt")), StandardCharsets.UTF_8));
        String good = "{\"id\":\"a\",\"version\":\"1.0.0\"}";
        for (String bad : new String[]{"../evil", "a/../../evil", "/evil", "a\\b", "config.ini", "Config.INI"})
            assertThrows(bad, IOException.class, () -> ModPackage.unpack(zip("mod.json", good, bad, ""), dir));
        assertThrows(IOException.class, () -> ModPackage.unpack(zip("x/mod.json", good), dir));
        assertThrows(Exception.class, () -> ModPackage.unpack(zip("mod.json", good.replace("\"a\"", "\"..\"")), dir));
    }

    @Test public void modsIni() {
        String ini = "# note\nrates = 1\nnetplay=0\n";
        assertEquals("# note\nrates = 0\nnetplay=0\n", Mods.setIni(ini, "rates", "0"));
        assertEquals(ini + "new = 1\n", Mods.setIni(ini, "new", "1"));
        assertEquals("a = 0\n", Mods.setIni("", "a", "0"));
        assertEquals("0", Mods.parseIni(ini).get("netplay"));
    }
}
