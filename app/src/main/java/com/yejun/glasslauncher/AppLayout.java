package com.yejun.glasslauncher;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java persistent placement state of the launcher:
 * - {@link #homeOrder}: the user's home order by package name (position = index)
 * - {@link #dock}: dock slots (fixed length = dockCount, "" = empty slot)
 * - {@link #hidden}: apps hidden from the home grid (still listed in App Library)
 *
 * "앱 위치는 그대로": the order is only ever changed by explicit user actions
 * (move / hide / dock edits). Reconciling with the installed app list removes
 * uninstalled packages and appends newly installed ones at the very end — existing
 * positions are never shuffled, and none of the UI settings touch this object.
 */
public final class AppLayout {

    public final List<String> homeOrder = new ArrayList<>();
    public final List<String> dock = new ArrayList<>();
    public final Set<String> hidden = new LinkedHashSet<>();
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

    /**
     * Syncs the layout with the currently installed packages:
     * uninstalled packages are removed everywhere, newly installed apps are appended at the
     * end of {@link #homeOrder} (never inserted before existing apps, and never auto-added to
     * the dock). Existing order, dock slots and hidden state are preserved.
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

        // Clean dock slots for uninstalled apps (slot positions stay put -> "" empty slot)
        while (dock.size() < this.dockCount) { dock.add(""); changed = true; }
        while (dock.size() > this.dockCount) { dock.remove(dock.size() - 1); changed = true; }
        for (int i = 0; i < dock.size(); i++) {
            String p = dock.get(i);
            if (!p.isEmpty() && !installed.contains(p)) {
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

        // Home order: keep installed entries in exactly the same relative positions
        List<String> next = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String p : homeOrder) {
            if (installed.contains(p) && seen.add(p)) {
                next.add(p);
            } else {
                changed = true;
            }
        }
        // Newly installed apps -> append at the very end (only if not already placed)
        for (String p : installed) {
            if (!seen.contains(p) && !dock.contains(p)) {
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
        java.util.Iterator<String> it = hidden.iterator();
        while (it.hasNext()) {
            if (!installed.contains(it.next())) {
                it.remove();
                changed = true;
            }
        }
        return changed;
    }

    /** Packages shown on the home grid: in order, installed, not hidden, not in the dock. */
    public List<String> gridPackages(Collection<String> installed) {
        List<String> out = new ArrayList<>();
        for (String p : homeOrder) {
            if (installed != null && !installed.contains(p)) continue;
            if (hidden.contains(p)) continue;
            if (dock.contains(p)) continue;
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
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("dockCount", dockCount);
        m.put("homeOrder", new ArrayList<>(homeOrder));
        m.put("dock", new ArrayList<>(dock));
        m.put("hidden", new ArrayList<>(hidden));
        return MiniJson.stringify(m);
    }

    public static AppLayout fromJson(String json) {
        AppLayout l = new AppLayout();
        Map<String, Object> m = MiniJson.asMap(MiniJson.parse(json));
        if (m == null) return null;
        l.dockCount = MiniJson.integer(m, "dockCount", 4) == 5 ? 5 : 4;
        for (String p : MiniJson.stringList(m, "homeOrder")) {
            if (!p.isEmpty() && !l.homeOrder.contains(p)) l.homeOrder.add(p);
        }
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
        return l;
    }
}
