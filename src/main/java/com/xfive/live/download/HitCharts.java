package com.xfive.live.download;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tangga lagu terpopuler saat ini (Apple Music "Most Played") per negara: id = Indonesia, us = barat.
 * Hanya daftar judul dan artis; audionya dicari terpisah (Audius penuh, atau cuplikan 30 detik dari Apple).
 */
public final class HitCharts {
    /** Alamat dasar (bisa diganti untuk pengujian). */
    public static volatile String base = "https://rss.marketingtools.apple.com";

    private HitCharts() {
    }

    /** year = tahun rilis (0 jika tidak diketahui). */
    public record Hit(String name, String artist, int year) {
        public Hit(String name, String artist) {
            this(name, artist, 0);
        }

        /** Kata kunci pencarian: judul lalu artis utama. */
        public String query() {
            return name + " " + firstArtist(artist);
        }
    }

    public static String url(String country, int count) {
        return base + "/api/v2/" + country + "/music/most-played/" + count + "/songs.json";
    }

    public static List<Hit> load(String country, int count) throws IOException {
        return parse(Http.getText(url(country, count), 2_000_000));
    }

    public static List<Hit> parse(String json) throws IOException {
        List<Hit> out = new ArrayList<>();
        try {
            Map<String, Object> root = MiniJson.asMap(MiniJson.parse(json));
            Map<String, Object> feed = root == null ? null : MiniJson.asMap(root.get("feed"));
            List<Object> results = feed == null ? null : MiniJson.asList(feed.get("results"));
            if (results == null) {
                throw new DownloadException("Chart answer was not understood", false);
            }
            for (Object o : results) {
                Map<String, Object> r = MiniJson.asMap(o);
                if (r == null) {
                    continue;
                }
                String name = MiniJson.str(r.get("name"));
                String artist = MiniJson.str(r.get("artistName"));
                if (name == null || name.isBlank()) {
                    continue;
                }
                out.add(new Hit(name.strip(), artist == null ? "" : artist.strip(), yearOf(MiniJson.str(r.get("releaseDate")))));
            }
        } catch (IllegalArgumentException e) {
            throw new DownloadException("Chart answer was not understood", false);
        }
        return out;
    }

    /** Tahun dari tanggal rilis "2026-05-22" (0 jika tidak terbaca). */
    static int yearOf(String date) {
        if (date == null || date.length() < 4) {
            return 0;
        }
        try {
            int y = Integer.parseInt(date.substring(0, 4));
            return y >= 1900 && y <= 2100 ? y : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Tangga satu tahun: gabungan beberapa tangga negara, hanya lagu yang dirilis pada tahun itu,
     * diselang-seling menurut peringkat (peringkat 1 tiap negara dulu), tanpa lagu kembar.
     */
    public static List<Hit> mergeYear(List<List<Hit>> charts, int year, int max) {
        List<Hit> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        int longest = 0;
        for (List<Hit> c : charts) {
            longest = Math.max(longest, c.size());
        }
        for (int rank = 0; rank < longest && out.size() < max; rank++) {
            for (List<Hit> c : charts) {
                if (rank >= c.size() || out.size() >= max) {
                    continue;
                }
                Hit h = c.get(rank);
                if (h.year() != year) {
                    continue;
                }
                if (seen.add(norm(h.name()) + "|" + norm(firstArtist(h.artist())))) {
                    out.add(h);
                }
            }
        }
        return out;
    }

    /** Memuat tangga tahun dari beberapa negara (yang gagal dilewati; semua gagal = kesalahan). */
    public static List<Hit> loadYear(int year, List<String> countries, int perCountry, int max) throws IOException {
        List<List<Hit>> all = new ArrayList<>();
        IOException last = null;
        for (String c : countries) {
            try {
                all.add(load(c, perCountry));
            } catch (IOException e) {
                last = e;
            }
        }
        if (all.isEmpty() && last != null) {
            throw last;
        }
        return mergeYear(all, year, max);
    }

    static String firstArtist(String artist) {
        String a = artist == null ? "" : artist;
        for (String sep : new String[] {",", " & ", " feat.", " ft.", " x ", " X "}) {
            int i = a.indexOf(sep);
            if (i > 0) {
                a = a.substring(0, i);
            }
        }
        return a.strip();
    }

    private static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("\\(.*?\\)|\\[.*?]", " ")
                .replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    /** Apakah judul dan nama pengunggah/artis sebuah hasil cocok dengan lagu tangga. */
    public static boolean matches(Hit hit, String title, String who) {
        String name = norm(hit.name());
        String artist = norm(firstArtist(hit.artist()));
        if (name.isEmpty()) {
            return false;
        }
        String t = norm(title);
        String w = norm(who);
        boolean nameOk = (" " + t + " ").contains(" " + name + " ");
        boolean artistOk = artist.isEmpty() || (" " + t + " " + w + " ").contains(" " + artist + " ")
                || w.contains(artist) || artist.contains(w) && !w.isEmpty();
        return nameOk && artistOk;
    }

    /**
     * Memilih hasil yang paling cocok dengan lagu tangga: judul lagu harus ada di judul hasil,
     * dan artis utama harus ada di judul atau nama pengunggah. Mengembalikan null jika tidak ada yang cocok
     * (lebih baik "tidak ada" daripada memutar lagu yang salah).
     */
    public static Song bestMatch(Hit hit, List<Song> songs) {
        for (Song s : songs) {
            if (matches(hit, s.title(), s.artist())) {
                return s;
            }
        }
        return null;
    }

    /**
     * Versi cover/unggahan lain dari lagu tangga: judulnya memuat judul lagu (artis boleh beda), bukan karaoke atau
     * instrumental. Yang berjudul "cover" didahulukan. Null jika tidak ada.
     */
    public static Song bestCover(Hit hit, List<Song> songs) {
        String name = norm(hit.name());
        if (name.length() < 3) {
            return null;
        }
        Song first = null;
        for (Song s : songs) {
            if (!(" " + norm(s.title()) + " ").contains(" " + name + " ")) {
                continue;
            }
            String raw = s.title().toLowerCase(Locale.ROOT);
            if (raw.contains("karaoke") || raw.contains("instrumental") || raw.contains("type beat")
                    || raw.contains("backing track")) {
                continue;
            }
            if (raw.contains("cover")) {
                return s;
            }
            if (first == null) {
                first = s;
            }
        }
        return first;
    }
}
