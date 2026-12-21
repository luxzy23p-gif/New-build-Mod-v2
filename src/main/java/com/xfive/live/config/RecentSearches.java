package com.xfive.live.config;

import java.util.List;

/** Daftar pencarian terakhir (terbaru di depan, tanpa kembar, maksimal 8). Murni Java supaya bisa diuji. */
public final class RecentSearches {
    public static final int MAX = 8;

    private RecentSearches() {
    }

    /** Menambahkan pencarian ke depan daftar; kurang dari 2 huruf diabaikan. Mengembalikan true jika daftar berubah. */
    public static boolean add(List<String> list, String query) {
        String t = query == null ? "" : query.strip().replaceAll("\\s+", " ");
        if (t.length() < 2) {
            return false;
        }
        if (!list.isEmpty() && list.get(0).equals(t)) {
            return false;
        }
        list.removeIf(x -> x.equalsIgnoreCase(t));
        list.add(0, t);
        while (list.size() > MAX) {
            list.remove(list.size() - 1);
        }
        return true;
    }
}
