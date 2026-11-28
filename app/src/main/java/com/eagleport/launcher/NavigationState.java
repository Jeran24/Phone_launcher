package com.eagleport.launcher;

import java.util.ArrayList;
import java.util.List;

/** Page history, separate from Android task history. Redraws never push pages. */
final class NavigationState {
    private final List<String> history = new ArrayList<>();
    private String page = "home";
    String current() { return page; }
    boolean go(String next) {
        if (next.equals(page)) return false;
        if (next.equals("home")) { home(); return true; }
        history.add(page);
        if (history.size() > 40) history.remove(0);
        page = next;
        return true;
    }
    String back() {
        page = history.isEmpty() ? "home" : history.remove(history.size() - 1);
        return page;
    }
    void home() { history.clear(); page = "home"; }
    ArrayList<String> snapshot() { return new ArrayList<>(history); }
    void restore(String current, List<String> saved) {
        history.clear(); history.addAll(saved); page = current;
    }
}
