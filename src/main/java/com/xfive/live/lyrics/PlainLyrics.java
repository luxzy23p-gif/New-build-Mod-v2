package com.xfive.live.lyrics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Cadangan terakhir supaya SEMUA lagu punya lirik: kalau tidak ada lirik bersinkron, lirik biasa (tanpa waktu)
 * disebar ke seluruh lagu menurut panjang tiap baris. Hasilnya perkiraan, bukan tepat: pemain bisa menggesernya
 * dengan Lyrics sync. Murni Java supaya bisa diuji.
 */
public final class PlainLyrics {
    /** Penanda di file .lrc: waktu lirik ini hanya perkiraan. */
    public static final String MARKER = "[by:xfive-estimated]";
    /** Selisih durasi terbesar (detik) agar lirik biasa dianggap lagu yang sama (versi lain boleh agak beda). */
    public static final double MAX_DIFF_SEC = 25.0;
    public static final int MIN_LINES = 4;

    private PlainLyrics() {
    }

    public static boolean isEstimated(String lrc) {
        return lrc != null && lrc.contains(MARKER);
    }

    /** Lirik biasa terbaik dari daftar kandidat (judul dan artis cocok, durasi tidak jauh), atau null. */
    public static String bestPlain(List<LyricsPicker.Candidate> list, String title, String artist, long durationMs) {
        if (list == null) {
            return null;
        }
        double want = durationMs / 1000.0;
        String best = null;
        double bestDiff = Double.MAX_VALUE;
        for (LyricsPicker.Candidate c : list) {
            if (c == null || c.instrumental() || c.plain() == null || c.plain().isBlank()) {
                continue;
            }
            double diff = c.durationSec() > 0 && durationMs > 0 ? Math.abs(c.durationSec() - want) : MAX_DIFF_SEC;
            if (diff > MAX_DIFF_SEC || !LyricsPicker.titleArtistOk(c, title, artist, diff)) {
                continue;
            }
            if (cleanLines(c.plain()).size() < MIN_LINES) {
                continue;
            }
            if (diff < bestDiff) {
                best = c.plain();
                bestDiff = diff;
            }
        }
        return best;
    }

    /** Baris lirik tanpa baris kosong dan tanpa penanda bagian seperti [Chorus]. */
    static List<String> cleanLines(String plain) {
        List<String> out = new ArrayList<>();
        if (plain == null) {
            return out;
        }
        for (String raw : plain.split("\\R")) {
            String t = raw.strip();
            if (t.isEmpty() || t.matches("^\\[[^]]*]$") || t.matches("^\\([^)]*\\)$") && t.length() > 25) {
                continue;
            }
            out.add(t);
        }
        return out;
    }

    /**
     * Teks LRC perkiraan: intro dilewati, lalu tiap baris mendapat bagian waktu sebanding dengan panjangnya
     * (ditambah sedikit jeda tetap), berakhir sebelum outro. Null jika liriknya terlalu pendek atau durasi tidak ada.
     */
    public static String estimatedLrc(String plain, long durationMs) {
        if (plain == null || durationMs <= 0L) {
            return null;
        }
        List<String> lines = cleanLines(plain);
        if (lines.size() < MIN_LINES) {
            return null;
        }
        double intro = Math.min(12_000.0, durationMs * 0.08);
        double outro = Math.max(8_000.0, durationMs * 0.06);
        double span = durationMs - intro - outro;
        if (span < lines.size() * 1_000.0) {
            intro = durationMs * 0.03;
            span = durationMs - intro - durationMs * 0.03;
        }
        double total = 0;
        double[] w = new double[lines.size()];
        for (int i = 0; i < w.length; i++) {
            w[i] = 6 + lines.get(i).length();
            total += w[i];
        }
        StringBuilder sb = new StringBuilder();
        sb.append(MARKER).append('\n');
        double t = intro;
        for (int i = 0; i < w.length; i++) {
            sb.append(stamp((long) t)).append(lines.get(i)).append('\n');
            t += span * (w[i] / total);
        }
        return sb.toString();
    }

    static String stamp(long ms) {
        long cs = ms / 10;
        return String.format(Locale.ROOT, "[%02d:%02d.%02d]", cs / 6000, (cs / 100) % 60, cs % 100);
    }
}
