package com.yejun.glasslauncher;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java persistent placement state of the launcher:
 * - {@link #homeOrder}: the user's home order by package name (position = index). A home folder
 *   occupies one slot through its token {@code "folder:<id>"}.
 * - {@link #dock}: dock slots (fixed length = dockCount, "" = empty slot)
 * - {@link #hidden}: apps hidden from the home grid (still listed in App Library)
 * - {@link #folders}: iOS-style home folders (id, name, packages)
 *
 * "앱 위치는 그대로": the order is only ever changed by explicit user actions
 * (move / hide / dock edits / folder edits). Reconciling with the installed app list removes
 * uninstalled packages and appends newly installed ones at the very end — existing positions are
 * never shuffled, and none of the UI settings touch this object. Layout JSON saved by v1.0.0
 * (without a "folders" key) loads as an empty folder list.
 */
public final class AppLayout {

    public static final String FOLDER_PREFIX = "folder:";

    public final List<String> homeOrder = new ArrayList<>();
    public final List<String> dock = new ArrayList<>();
    public final Set<String> hidden = new LinkedHashSet<>();
    public final List<AppFolder> folders = new ArrayList<>();
    public int dockCount = 4;

    public static AppLayout createDefault(List<String> installedSorted, int dockCount) {
        AppLayout l = new AppLayout();
        l.dockCount = (dockCount == 5) ? 5 : 4;
        if (installedSorted != null) {
            for (String p : installedSorted) {
                if (p != null && !p.isEmpty() && !l.homeOrder.contains(p)) l.homeOrder.add(p);
            }
        }
        l.dock.addAll(LauncherLogic.defaultDock(l.homeOrder, l.dockCount));
        while (l.dock.size() < l.dockCount) l.dock.add("");
        while (l.dock.size() > l.dockCount) l.dock.remove(l.dock.size() - 1);
        return l;
    }

    // ---------------- folder token helpers ----------------

    public static boolean isFolderToken(String s) {
        return s != null && s.startsWith(FOLDER_PREFIX) && s.length() > FOLDER_PREFIX.length();
    }

    public static String folderToken(String folderId) {
        return FOLDER_PREFIX + folderId;
    }

    public static String folderIdFromToken(String token) {
        return isFolderToken(token) ? token.substring(FOLDER_PREFIX.length()) : "";
    }

    public AppFolder findFolder(String id) {
        if (id == null) return null;
        for (AppFolder f : folders) if (id.equals(f.id)) return f;
        return null;
    }

    public AppFolder folderByToken(String token) {
        return findFolder(folderIdFromToken(token));
    }

    public AppFolder folderContaining(String pkg) {
        if (pkg == null) return null;
        for (AppFolder f : folders) if (f.contains(pkg)) return f;
        return null;
    }

    public boolean isInFolder(String pkg) {
        return folderContaining(pkg) != null;
    }

    private String newFolderId() {
        int n = 1;
        while (findFolder("f" + n) != null) n++;
        return "f" + n;
    }

    // ---------------- folder CRUD ----------------

    /** Creates a folder holding {@code pkg} at that app's current home slot (or the end). */
    public String createFolderWith(String pkg, String name) {
        if (pkg == null || pkg.isEmpty()) return null;
        return createFolderWithPackages(Collections.singletonList(pkg), name);
    }

    /**
     * Creates a new folder from {@code pkgs}, keeping the home slot of the earliest of them.
     * The packages are removed from the grid/dock/hidden (and any old folder) so nothing is
     * duplicated. Returns the new folder id, or null when there is nothing to put in it.
     */
    public String createFolderWithPackages(List<String> pkgs, String name) {
        if (pkgs == null) return null;
        List<String> clean = new ArrayList<>();
        for (String p : pkgs) {
            if (p != null && !p.isEmpty() && !clean.contains(p)) clean.add(p);
        }
        if (clean.isEmpty()) return null;

        int insertAt = -1;
        int removedBefore = 0;
        for (String p : clean) {
            int idx = homeOrder.indexOf(p);
            if (idx >= 0) {
                if (insertAt < 0 || idx < insertAt) insertAt = idx;
            }
        }
        if (insertAt < 0) insertAt = homeOrder.size();
        for (String p : clean) {
            int idx = homeOrder.indexOf(p);
            if (idx >= 0 && idx < insertAt) removedBefore++;
        }
        // detach from any existing folder (may delete an emptied folder and reinsert the app)
        for (String p : clean) detachFromFolder(p);
        for (String p : clean) {
            int dockIdx = dock.indexOf(p);
            if (dockIdx >= 0) dock.set(dockIdx, "");
            hidden.remove(p);
            homeOrder.remove(p);
        }
        int at = LauncherLogic.clamp(insertAt - removedBefore, 0, homeOrder.size());
        String id = newFolderId();
        AppFolder f = new AppFolder(id, (name == null || name.trim().isEmpty()) ? "새 폴더" : name);
        for (String p : clean) f.add(p);
        folders.add(f);
        homeOrder.add(at, folderToken(id));
        return id;
    }

    /** Adds {@code pkg} to an existing folder. A package never lives in two folders at once. */
    public boolean addToFolder(String folderId, String pkg) {
        AppFolder f = findFolder(folderId);
        if (f == null || pkg == null || pkg.isEmpty() || f.contains(pkg)) return false;
        detachFromFolder(pkg);
        int dockIdx = dock.indexOf(pkg);
        if (dockIdx >= 0) dock.set(dockIdx, "");
        hidden.remove(pkg);
        homeOrder.remove(pkg);
        return f.add(pkg);
    }

    /** Removes {@code pkg} from whatever folder holds it; the app returns next to that folder. */
    private void detachFromFolder(String pkg) {
        AppFolder f = folderContaining(pkg);
        if (f != null) removeFromFolder(f.id, pkg);
    }

    /**
     * "폴더에서 꺼내기": the app returns to the home grid right after its folder. An emptied
     * folder is removed together with its slot token.
     */
    public boolean removeFromFolder(String folderId, String pkg) {
        AppFolder f = findFolder(folderId);
        if (f == null || !f.remove(pkg)) return false;
        String token = folderToken(folderId);
        int ti = homeOrder.indexOf(token);
        if (ti >= 0) homeOrder.add(ti + 1, pkg);
        else if (!homeOrder.contains(pkg)) homeOrder.add(pkg);
        if (f.size() == 0) {
            folders.remove(f);
            homeOrder.remove(token);
        }
        return true;
    }

    public boolean renameFolder(String folderId, String name) {
        AppFolder f = findFolder(folderId);
        return f != null && f.rename(name);
    }

    /** Dissolves a folder: its apps go back onto the grid at the folder's slot. */
    public boolean dissolveFolder(String folderId) {
        AppFolder f = findFolder(folderId);
        if (f == null) return false;
        String token = folderToken(folderId);
        int ti = homeOrder.indexOf(token);
        homeOrder.remove(token);
        int at = ti >= 0 ? Math.min(ti, homeOrder.size()) : homeOrder.size();
        for (String p : f.packages) {
            if (!homeOrder.contains(p)) homeOrder.add(at++, p);
        }
        folders.remove(f);
        return true;
    }

    // ---------------- reconcile ----------------

    /**
     * Syncs the layout with the currently installed packages:
     * uninstalled packages are removed everywhere (including inside folders), newly installed apps
     * are appended at the end of {@link #homeOrder} (never inserted before existing apps, and never
     * auto-added to the dock or a folder). Existing order, folder slots, dock slots and hidden
     * state are preserved. An emptied folder disappears with its slot token.
     *
     * @return true when anything changed
     */
    public boolean reconcile(List<String> installedSorted, int dockCount) {
        boolean changed = false;
        int wantedDock = (dockCount == 5) ? 5 : 4;
        if (this.dockCount != wantedDock) {
            resizeDock(wantedDock);
            changed = true;
        }
        Set<String> installed = new LinkedHashSet<>();
        if (installedSorted != null) installed.addAll(installedSorted);

        // ---- folders: drop uninstalled packages & cross-folder duplicates, delete empty folders
        List<AppFolder> nextFolders = new ArrayList<>();
        Set<String> folderPkgs = new LinkedHashSet<>();
        Set<String> validTokens = new LinkedHashSet<>();
        for (AppFolder f : folders) {
            AppFolder nf = new AppFolder(f.id, f.name);
            for (String p : f.packages) {
                if (installed.contains(p) && folderPkgs.add(p)) {
                    nf.add(p);
                } else {
                    changed = true;
                }
            }
            if (nf.size() > 0) {
                nextFolders.add(nf);
                validTokens.add(folderToken(nf.id));
            } else {
                changed = true;
            }
        }
        if (nextFolders.size() != folders.size()) changed = true;
        for (int i = 0; i < nextFolders.size() && !changed; i++) {
            if (!nextFolders.get(i).equals(folders.get(i))) changed = true;
        }
        if (changed) {
            folders.clear();
            folders.addAll(nextFolders);
        }

        // Clean dock slots for uninstalled apps (slot positions stay put -> "" empty slot)
        while (dock.size() < this.dockCount) { dock.add(""); changed = true; }
        while (dock.size() > this.dockCount) { dock.remove(dock.size() - 1); changed = true; }
        for (int i = 0; i < dock.size(); i++) {
            String p = dock.get(i);
            if (!p.isEmpty() && (!installed.contains(p) || folderPkgs.contains(p))) {
                dock.set(i, "");
                changed = true;
            }
        }
        // Also clear duplicate dock entries defensively
        Set<String> seenDock = new LinkedHashSet<>();
        for (int i = 0; i < dock.size(); i++) {
            String p = dock.get(i);
            if (!p.isEmpty() && !seenDock.add(p)) {
                dock.set(i, "");
                changed = true;
            }
        }

        // Home order: keep installed entries & folder tokens in exactly the same relative positions
        List<String> next = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String p : homeOrder) {
            if (isFolderToken(p)) {
                if (validTokens.contains(p) && seen.add(p)) next.add(p);
                else changed = true;
            } else if (installed.contains(p) && !folderPkgs.contains(p) && seen.add(p)) {
                next.add(p);
            } else {
                changed = true;
            }
        }
        // A surviving folder whose token went missing gets its slot at the end (never lost)
        for (AppFolder f : folders) {
            String token = folderToken(f.id);
            if (!seen.contains(token)) {
                next.add(token);
                seen.add(token);
                changed = true;
            }
        }
        // Newly installed apps -> append at the very end (only if not already placed)
        for (String p : installed) {
            if (!seen.contains(p) && !dock.contains(p) && !folderPkgs.contains(p)) {
                next.add(p);
                seen.add(p);
                changed = true;
            }
        }
        if (next.size() != homeOrder.size() || !next.equals(homeOrder)) {
            homeOrder.clear();
            homeOrder.addAll(next);
            changed = true;
        }

        // Hidden state: drop uninstalled packages only
        Iterator<String> it = hidden.iterator();
        while (it.hasNext()) {
            if (!installed.contains(it.next())) {
                it.remove();
                changed = true;
            }
        }
        return changed;
    }

    // ---------------- grid queries ----------------

    /** Home grid entries in order: app package names and {@code folder:<id>} tokens. */
    public List<String> gridEntries(Collection<String> installed) {
        List<String> out = new ArrayList<>();
        for (String p : homeOrder) {
            if (isFolderToken(p)) {
                AppFolder f = folderByToken(p);
                if (f == null || dock.contains(p)) continue;
                boolean any = false;
                for (String fp : f.packages) {
                    if (installed == null || installed.contains(fp)) { any = true; break; }
                }
                if (any) out.add(p);
            } else {
                if (installed != null && !installed.contains(p)) continue;
                if (hidden.contains(p)) continue;
                if (dock.contains(p)) continue;
                if (isInFolder(p)) continue;
                out.add(p);
            }
        }
        return out;
    }

    /** Packages shown on the home grid: in order, installed, not hidden, not in the dock/folder. */
    public List<String> gridPackages(Collection<String> installed) {
        List<String> out = new ArrayList<>();
        for (String p : homeOrder) {
            if (isFolderToken(p)) continue;
            if (installed != null && !installed.contains(p)) continue;
            if (hidden.contains(p)) continue;
            if (dock.contains(p)) continue;
            if (isInFolder(p)) continue;
            out.add(p);
        }
        return out;
    }

    /** Packages that are placed in the dock but not installed are ignored by the UI. */
    public String dockSlot(int slot) {
        if (slot < 0 || slot >= dock.size()) return "";
        String p = dock.get(slot);
        return p == null ? "" : p;
    }

    public boolean isInDock(String pkg) {
        return pkg != null && !pkg.isEmpty() && dock.contains(pkg);
    }

    public int dockSlotOf(String pkg) {
        return dock.indexOf(pkg);
    }

    /**
     * Puts {@code pkg} into {@code slot}. If the app already sits in another dock slot the two
     * slots are swapped, so no duplicate ever appears and every other slot keeps its place.
     */
    public boolean setDockSlot(int slot, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        while (dock.size() < dockCount) dock.add("");
        if (slot < 0 || slot >= dockCount) return false;
        int existing = dock.indexOf(pkg);
        String old = dock.get(slot);
        if (existing == slot) return false;
        if (existing < 0) detachFromFolder(pkg); // an app in a folder comes out when docked
        dock.set(slot, pkg);
        if (existing >= 0) dock.set(existing, old);
        return true;
    }

    public boolean clearDockSlot(int slot) {
        while (dock.size() < dockCount) dock.add("");
        if (slot < 0 || slot >= dockCount) return false;
        if (dock.get(slot).isEmpty()) return false;
        dock.set(slot, "");
        return true;
    }

    /** Growing adds empty slots at the end; shrinking drops trailing slots (apps stay in homeOrder). */
    public void resizeDock(int newCount) {
        int n = (newCount == 5) ? 5 : 4;
        while (dock.size() < n) dock.add("");
        while (dock.size() > n) dock.remove(dock.size() - 1);
        dockCount = n;
    }

    public boolean hide(String pkg) {
        return pkg != null && !pkg.isEmpty() && hidden.add(pkg);
    }

    public boolean unhide(String pkg) {
        return pkg != null && hidden.remove(pkg);
    }

    public boolean isHidden(String pkg) {
        return hidden.contains(pkg);
    }

    // ---------------- persistence ----------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("dockCount", dockCount);
        m.put("homeOrder", new ArrayList<>(homeOrder));
        m.put("dock", new ArrayList<>(dock));
        m.put("hidden", new ArrayList<>(hidden));
        List<Object> fs = new ArrayList<>();
        for (AppFolder f : folders) fs.add(f.toMap());
        m.put("folders", fs);
        return MiniJson.stringify(m);
    }

    public static AppLayout fromJson(String json) {
        AppLayout l = new AppLayout();
        Map<String, Object> m = MiniJson.asMap(MiniJson.parse(json));
        if (m == null) return null;
        l.dockCount = MiniJson.integer(m, "dockCount", 4) == 5 ? 5 : 4;

        // v1.0.0 compatibility: layouts saved before folders existed have no "folders" key.
        List<Object> rawFolders = MiniJson.list(m, "folders");
        if (rawFolders != null) {
            for (Object o : rawFolders) {
                AppFolder f = AppFolder.fromMap(MiniJson.asMap(o));
                if (f == null || l.findFolder(f.id) != null) continue;
                l.folders.add(f);
            }
        }
        Set<String> folderPkgs = new LinkedHashSet<>();
        for (AppFolder f : l.folders) folderPkgs.addAll(f.packages);

        List<String> order = new ArrayList<>();
        for (String p : MiniJson.stringList(m, "homeOrder")) {
            if (p.isEmpty()) continue;
            if (isFolderToken(p)) {
                if (l.folderByToken(p) != null && !order.contains(p)) order.add(p);
            } else if (!folderPkgs.contains(p) && !order.contains(p)) {
                order.add(p);
            }
        }
        l.homeOrder.addAll(order);
        for (String p : MiniJson.stringList(m, "dock")) {
            l.dock.add(p == null ? "" : p);
        }
        while (l.dock.size() < l.dockCount) l.dock.add("");
        while (l.dock.size() > l.dockCount) l.dock.remove(l.dock.size() - 1);
        for (String p : MiniJson.stringList(m, "hidden")) {
            if (!p.isEmpty()) l.hidden.add(p);
        }
        return l;
    }

    public AppLayout copy() {
        AppLayout l = new AppLayout();
        l.dockCount = dockCount;
        l.homeOrder.addAll(homeOrder);
        l.dock.addAll(dock);
        l.hidden.addAll(hidden);
        for (AppFolder f : folders) l.folders.add(f.copy());
        return l;
    }
}
