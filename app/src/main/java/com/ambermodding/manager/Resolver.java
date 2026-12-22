package com.ambermodding.manager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Chooses the versions to install: the newest ones that fit the loader and the other mods. */
final class Resolver {
    /** No version of a needed mod fits. */
    static final class Unresolved extends Exception {
        final String id, range;

        Unresolved(String id, String range) {
            super(id + " " + range);
            this.id = id;
            this.range = range;
        }
    }

    private final Catalog catalog;
    private final Map<String, Mod> installed;
    private final String loader;  // null: unknown, fits everything

    private final Map<String, Catalog.Version> chosen = new HashMap<>();
    private final List<Catalog.Version> order = new ArrayList<>();

    Resolver(Catalog catalog, Map<String, Mod> installed, String loader) {
        this.catalog = catalog;
        this.installed = installed;
        this.loader = loader;
    }

    /** The version an install or update of `id` would bring, or null. */
    Catalog.Version newest(String id) { return newest(id, "", null); }

    boolean hasUpdate(String id) {
        Mod have = installed.get(id);
        Catalog.Version v = newest(id);
        return have != null && v != null && (have.broken || Versions.compare(have.version, v.version) < 0);
    }

    private Catalog.Version newest(String id, String range, Collection<String> replaced) {
        Catalog.Entry e = catalog.mods.get(id);
        if (e == null) return null;
        for (Catalog.Version v : e.versions) {
            if (loader != null && !Versions.satisfies(loader, v.loader)) continue;
            if (Versions.satisfies(v.version, range) && fitsInstalled(v, replaced)) return v;
        }
        return null;
    }

    /** False if an installed mod that stays as it is would stop working with this version. */
    private boolean fitsInstalled(Catalog.Version v, Collection<String> replaced) {
        Mod have = installed.get(v.id);
        for (Mod m : installed.values()) {
            String range = m.dependencies.get(v.id);
            if (range == null || replaced != null && replaced.contains(m.id)) continue;
            boolean worksNow = have != null && !have.broken && Versions.satisfies(have.version, range);
            if (worksNow && !Versions.satisfies(v.version, range)) return false;
        }
        return true;
    }

    /** The given mods and what they need, dependencies first. Use a Resolver for one plan only. */
    List<Catalog.Version> plan(Collection<String> ids) throws Unresolved {
        for (String id : ids) add(id, "", ids, true);
        return order;
    }

    private void add(String id, String range, Collection<String> wanted, boolean replace) throws Unresolved {
        Catalog.Version v = chosen.get(id);
        if (v != null) {
            if (!Versions.satisfies(v.version, range)) throw new Unresolved(id, range);
            return;
        }
        Mod have = installed.get(id);
        if (!replace && !wanted.contains(id) && have != null && !have.broken && Versions.satisfies(have.version, range)) return;
        v = newest(id, range, wanted);
        if (v == null) throw new Unresolved(id, range);
        chosen.put(id, v);
        for (Map.Entry<String, String> d : v.dependencies.entrySet()) add(d.getKey(), d.getValue(), wanted, false);
        order.add(v);
    }
}
