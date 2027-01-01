package com.yejun.glasslauncher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java iOS-style home folder: id, editable name and the ordered package list it holds.
 * Folders live inside {@link AppLayout}; the home slot is the "folder:&lt;id&gt;" token kept in
 * {@code AppLayout.homeOrder} so the folder keeps its exact place on the grid.
 */
public final class AppFolder {

    public String id;
    public String name;
    public final List<String> packages = new ArrayList<>();

    public AppFolder(String id, String name) {
        this.id = id == null ? "" : id;
        this.name = (name == null || name.trim().isEmpty()) ? "폴더" : name.trim();
    }

    /** Adds a package once (no duplicates, empty ignored). */
    public boolean add(String pkg) {
        if (pkg == null || pkg.isEmpty() || packages.contains(pkg)) return false;
        packages.add(pkg);
        return true;
    }

    public boolean remove(String pkg) {
        return pkg != null && packages.remove(pkg);
    }

    public boolean contains(String pkg) {
        return pkg != null && packages.contains(pkg);
    }

    public int size() { return packages.size(); }

    public boolean isEmpty() { return packages.isEmpty(); }

    public boolean rename(String newName) {
        if (newName == null) return false;
        String t = newName.trim();
        if (t.isEmpty()) return false;
        if (t.length() > 24) t = t.substring(0, 24);
        if (t.equals(name)) return false;
        name = t;
        return true;
    }

    public AppFolder copy() {
        AppFolder f = new AppFolder(id, name);
        f.packages.addAll(packages);
        return f;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("packages", new ArrayList<>(packages));
        return m;
    }

    public static AppFolder fromMap(Map<String, Object> m) {
        if (m == null) return null;
        String id = MiniJson.str(m, "id", "");
        if (id.isEmpty()) return null;
        String name = MiniJson.str(m, "name", "폴더");
        AppFolder f = new AppFolder(id, name);
        for (String p : MiniJson.stringList(m, "packages")) {
            if (!p.isEmpty()) f.add(p);
        }
        return f;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AppFolder)) return false;
        AppFolder f = (AppFolder) o;
        return id.equals(f.id) && name.equals(f.name) && packages.equals(f.packages);
    }

    @Override
    public int hashCode() {
        return id.hashCode() * 31 + packages.hashCode();
    }
}
