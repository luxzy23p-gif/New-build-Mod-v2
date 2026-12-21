package com.xfive.live.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Properties;

/** Pengaturan X FIVE LIVE, disimpan di config/xfive-live.properties. Nilai di luar batas dikunci ke batas. */
public final class XFiveConfig {
    public static final String FILE_NAME = "xfive-live.properties";

    // General
    public boolean enableMod = true;
    public boolean showHud = true;
    public float hudScale = 1.0f;
    public float hudOpacity = 0.85f;
    public boolean dynamicIsland = true;
    public int islandW = 300;           // lebar Dynamic Bar, 220..520
    public int islandH = 84;            // tinggi Dynamic Bar, 76..160
    public int islandColor = 0;         // 0 ikut tema, 1..5 warna tetap
    public boolean islandShowPaused = false;
    public boolean islandAutoHide = false;  // kartu menutup sendiri setelah beberapa detik
    public int islandShowSec = 5;          // lama kartu terbuka, 2..30 detik
    public boolean islandCard = true;   // true = kartu lengkap, false = pil kecil

    // Music
    public boolean enableMusic = true;
    public float defaultVolume = 0.8f;
    public boolean autoResume = false;
    public boolean showArtwork = true;
    public String musicFolder = "";
    public int repeatMode = 1;          // 0 mati, 1 semua, 2 satu
    public boolean shuffle = false;
    public final Set<String> favoriteMusic = new LinkedHashSet<>();
    /** Lagu online favorit (tanpa unduh): satu baris per lagu, lihat download.FavoriteSongs. */
    public final java.util.List<String> favoriteOnline = new java.util.ArrayList<>();
    /** Pencarian lagu terakhir (terbaru di depan), lihat config.RecentSearches. */
    public final java.util.List<String> recentSearches = new java.util.ArrayList<>();

    // Lyrics
    public boolean enableLyrics = true;
    /** Unduh lirik sinkron otomatis dari lrclib.net jika file .lrc tidak ada. */
    public boolean autoLyrics = true;
    /** Cari lirik juga di Better Lyrics jika LRCLIB tidak punya. */
    public boolean betterLyrics = true;
    /** Cari juga di NetEase dan Kugou kalau LRCLIB tidak punya lagunya. */
    public boolean moreLyricSources = true;
    /** Lagu tanpa lirik bersinkron: pakai lirik biasa dengan waktu perkiraan, supaya semua lagu punya lirik. */
    public boolean lyricsEstimate = true;
    /** Link overlay SociaBuzz yang ditempel pemain (kosong = belum diisi). */
    public String overlayAlert = "";
    public String overlayMedia = "";
    public String overlaySong = "";
    /** Hits yang tidak ada versi penuh resminya diputar dari versi cover (Audius) agar tidak cuma 30 detik. */
    public boolean coverFallback = true;
    public int lyricsFontSize = 10;
    public int highlightColor = 0x40DFFF;
    public int lyricsPosition = 2; // 0 = atas, 1 = tengah, 2 = bawah
    public boolean lyricsMinimal = false;
    /** Animasi baris aktif, lihat LyricStyle.IDS. */
    public String lyricsAnim = "fade";
    /** Sorot karaoke: huruf terisi warna sorot sesuai waktu nyanyi. */
    public boolean lyricsKaraoke = true;
    /** Tampilkan baris sebelumnya dan berikutnya (redup). */
    public boolean lyricsPreview = true;
    public boolean lyricsBubble = true;
    /** Lirik sebagai pil di atas layar (sejajar notch/Dynamic Island), bukan melayang di tengah. */
    public boolean lyricsPill = true;
    /** Alert donasi di layar (sumber: tombol Test, nanti layanan donasi). */
    public boolean donationAlerts = true;
    /** Lama satu alert donasi tampil (detik). */
    public int donationSeconds = 6;
    /** Titik hitung mundur saat jeda instrumental panjang. */
    public boolean lyricsCountdown = true;
    /** Halaman Specs memakai spesifikasi perangkat yang terdeteksi (jika gagal, memakai preset). */
    public boolean specAuto = true;
    /** Geser sinkron lirik dalam ms (-3000..3000). Plus = lirik muncul lebih lambat. */
    public int lyricsOffsetMs = 0;

    // Appearance
    public String theme = "purple"; // lihat Themes.IDS
    /** UI skin: glass (Liquid Glass Lite) atau dark_music (matte music-player style). */
    public float customHue = 0.74f;   // warna kustom (tema "custom")
    public float customSat = 0.64f;
    public float customVal = 1.00f;
    public String themeStyle = "glass";
    public float customTransparency = 0.85f;
    public boolean animations = true;
    /** Font UI, lihat Fonts.IDS. */
    public String uiFont = "default";

    /**
     * Posisi HUD per komponen: musicHud, dynamicIsland, lyricsHud. Nilai = {x, y}.
     * Nilai -1 berarti posisi default (dynamicIsland di tengah atas, lyricsHud mengikuti preset).
     */
    public final Map<String, int[]> hudPositions = new HashMap<>();

    private final Path file;

    public XFiveConfig(Path configDir) {
        this.file = configDir.resolve(FILE_NAME);
        resetHudPositions();
    }

    public Path file() {
        return file;
    }

    public void resetHudPositions() {
        hudPositions.clear();
        hudPositions.put("musicHud", new int[] {8, 8});
        hudPositions.put("dynamicIsland", new int[] {-1, -1});
        hudPositions.put("lyricsHud", new int[] {-1, -1});
    }

    public void load() {
        Properties p = new Properties();
        if (Files.exists(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                p.load(in);
            } catch (IOException e) {
                return; // pakai default jika file rusak
            }
        }
        enableMod = bool(p, "general.enableMod", enableMod);
        showHud = bool(p, "general.showHud", showHud);
        hudScale = flt(p, "general.hudScale", hudScale, 0.5f, 2.0f);
        hudOpacity = flt(p, "general.hudOpacity", hudOpacity, 0.1f, 1.0f);
        dynamicIsland = bool(p, "general.dynamicIsland", dynamicIsland);
        islandW = integer(p, "island.width", islandW, 0, 520);
        islandH = integer(p, "island.height", islandH, 0, 160);
        islandColor = integer(p, "island.color", islandColor, 0, 5);
        islandShowPaused = bool(p, "island.showPaused", islandShowPaused);
        islandAutoHide = bool(p, "island.autoHide", islandAutoHide);
        islandShowSec = integer(p, "island.showSec", islandShowSec, 2, 30);
        islandCard = bool(p, "island.card", islandCard);

        enableMusic = bool(p, "music.enable", enableMusic);
        defaultVolume = flt(p, "music.defaultVolume", defaultVolume, 0f, 1f);
        autoResume = bool(p, "music.autoResume", autoResume);
        showArtwork = bool(p, "music.showArtwork", showArtwork);
        musicFolder = p.getProperty("music.folder", musicFolder);
        repeatMode = integer(p, "music.repeat", repeatMode, 0, 2);
        shuffle = bool(p, "music.shuffle", shuffle);
        favoriteMusic.clear();
        String savedFavorites = p.getProperty("music.favorites", "");
        // Pemisah baru = baris baru. File lama memakai "\\n" (garis miring + n) yang dulu tidak terbaca
        // dengan benar, sehingga beberapa favorit tergabung jadi satu dan hilang dari daftar.
        for (String item : savedFavorites.split("\\r?\\n|\\\\n")) if (!item.isBlank()) favoriteMusic.add(item.strip());
        favoriteOnline.clear();
        for (String item : p.getProperty("music.favoriteOnline", "").split("\\r?\\n")) {
            if (!item.isBlank()) favoriteOnline.add(item.strip());
        }
        recentSearches.clear();
        for (String item : p.getProperty("search.recent", "").split("\\r?\\n")) {
            if (!item.isBlank() && recentSearches.size() < RecentSearches.MAX) recentSearches.add(item.strip());
        }

        enableLyrics = bool(p, "lyrics.enable", enableLyrics);
        autoLyrics = bool(p, "lyrics.auto", autoLyrics);
        betterLyrics = bool(p, "lyrics.betterlyrics", betterLyrics);
        moreLyricSources = bool(p, "lyrics.more", moreLyricSources);
        lyricsEstimate = bool(p, "lyrics.estimate", lyricsEstimate);
        overlayAlert = clean(com.xfive.live.donate.OverlayLink.normalize(p.getProperty("donation.link.alert", "")));
        overlayMedia = clean(com.xfive.live.donate.OverlayLink.normalize(p.getProperty("donation.link.media", "")));
        overlaySong = clean(com.xfive.live.donate.OverlayLink.normalize(p.getProperty("donation.link.song", "")));
        coverFallback = bool(p, "online.cover", coverFallback);
        lyricsFontSize = integer(p, "lyrics.fontSize", lyricsFontSize, 6, 20);
        highlightColor = integer(p, "lyrics.highlightColor", highlightColor, 0, 0xFFFFFF);
        lyricsPosition = integer(p, "lyrics.position", lyricsPosition, 0, 2);
        lyricsMinimal = bool(p, "lyrics.minimal", lyricsMinimal);
        lyricsAnim = com.xfive.live.lyrics.LyricStyle.normalize(p.getProperty("lyrics.anim", lyricsAnim));
        lyricsKaraoke = bool(p, "lyrics.karaoke", lyricsKaraoke);
        lyricsPreview = bool(p, "lyrics.preview", lyricsPreview);
        lyricsBubble = bool(p, "lyrics.bubble", lyricsBubble);
        lyricsPill = bool(p, "lyrics.pill", lyricsPill);
        donationAlerts = bool(p, "donation.alerts", donationAlerts);
        donationSeconds = integer(p, "donation.seconds", donationSeconds, 3, 15);
        lyricsCountdown = bool(p, "lyrics.countdown", lyricsCountdown);
        specAuto = bool(p, "specs.auto", specAuto);
        lyricsOffsetMs = integer(p, "lyrics.offsetMs", lyricsOffsetMs, -3000, 3000);

        theme = Themes.normalize(p.getProperty("appearance.theme", theme));
        customHue = flt(p, "appearance.customHue", customHue, 0f, 1f);
        customSat = flt(p, "appearance.customSat", customSat, 0f, 1f);
        customVal = flt(p, "appearance.customVal", customVal, 0f, 1f);
        applyCustomColor();
        themeStyle = "dark_music".equals(p.getProperty("appearance.style", themeStyle).strip()) ? "dark_music" : "glass";
        customTransparency = flt(p, "appearance.transparency", customTransparency, 0.1f, 1f);
        animations = bool(p, "appearance.animations", animations);
        uiFont = Fonts.normalize(p.getProperty("appearance.font", uiFont));

        for (String key : hudPositions.keySet()) {
            int[] pos = hudPositions.get(key);
            pos[0] = integer(p, "hud." + key + ".x", pos[0], -10_000, 10_000);
            pos[1] = integer(p, "hud." + key + ".y", pos[1], -10_000, 10_000);
        }
    }

    /** Menyalin warna kustom ke Themes supaya semua bagian UI dan HUD memakainya. */
    public void applyCustomColor() {
        Themes.setCustomHsv(customHue, customSat, customVal);
    }

    public void save() {
        Properties p = new Properties();
        put(p, "general.enableMod", enableMod);
        put(p, "general.showHud", showHud);
        put(p, "general.hudScale", hudScale);
        put(p, "general.hudOpacity", hudOpacity);
        put(p, "general.dynamicIsland", dynamicIsland);
        put(p, "island.width", islandW);
        put(p, "island.height", islandH);
        put(p, "island.color", islandColor);
        put(p, "island.showPaused", islandShowPaused);
        put(p, "island.autoHide", islandAutoHide);
        put(p, "island.showSec", islandShowSec);
        put(p, "island.card", islandCard);

        put(p, "music.enable", enableMusic);
        put(p, "music.defaultVolume", defaultVolume);
        put(p, "music.autoResume", autoResume);
        put(p, "music.showArtwork", showArtwork);
        put(p, "music.folder", musicFolder);
        put(p, "music.repeat", repeatMode);
        put(p, "music.shuffle", shuffle);
        put(p, "music.favorites", String.join("\n", favoriteMusic));
        put(p, "music.favoriteOnline", String.join("\n", favoriteOnline));
        put(p, "search.recent", String.join("\n", recentSearches));

        put(p, "lyrics.enable", enableLyrics);
        put(p, "lyrics.auto", autoLyrics);
        put(p, "lyrics.betterlyrics", betterLyrics);
        put(p, "lyrics.more", moreLyricSources);
        put(p, "lyrics.estimate", lyricsEstimate);
        put(p, "donation.link.alert", overlayAlert);
        put(p, "donation.link.media", overlayMedia);
        put(p, "donation.link.song", overlaySong);
        put(p, "online.cover", coverFallback);
        put(p, "lyrics.fontSize", lyricsFontSize);
        put(p, "lyrics.highlightColor", highlightColor);
        put(p, "lyrics.position", lyricsPosition);
        put(p, "lyrics.minimal", lyricsMinimal);
        put(p, "lyrics.anim", lyricsAnim);
        put(p, "lyrics.karaoke", lyricsKaraoke);
        put(p, "lyrics.preview", lyricsPreview);
        put(p, "lyrics.bubble", lyricsBubble);
        put(p, "lyrics.pill", lyricsPill);
        put(p, "donation.alerts", donationAlerts);
        put(p, "donation.seconds", donationSeconds);
        put(p, "lyrics.countdown", lyricsCountdown);
        put(p, "specs.auto", specAuto);
        put(p, "lyrics.offsetMs", lyricsOffsetMs);

        put(p, "appearance.theme", theme);
        put(p, "appearance.customHue", customHue);
        put(p, "appearance.customSat", customSat);
        put(p, "appearance.customVal", customVal);
        put(p, "appearance.style", themeStyle);
        put(p, "appearance.transparency", customTransparency);
        put(p, "appearance.animations", animations);
        put(p, "appearance.font", uiFont);

        for (Map.Entry<String, int[]> e : hudPositions.entrySet()) {
            put(p, "hud." + e.getKey() + ".x", e.getValue()[0]);
            put(p, "hud." + e.getKey() + ".y", e.getValue()[1]);
        }

        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                p.store(out, "X FIVE LIVE configuration");
            }
        } catch (IOException ignored) {
            // gagal menyimpan tidak boleh membuat game crash
        }
    }

    private static String clean(String v) {
        return v == null ? "" : v;
    }

    private static void put(Properties p, String key, Object value) {
        p.setProperty(key, String.valueOf(value));
    }

    private static boolean bool(Properties p, String key, boolean def) {
        String v = p.getProperty(key);
        return v == null ? def : Boolean.parseBoolean(v.strip());
    }

    private static float flt(Properties p, String key, float def, float min, float max) {
        try {
            return clamp(Float.parseFloat(p.getProperty(key, Float.toString(def)).strip()), min, max);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static int integer(Properties p, String key, int def, int min, int max) {
        try {
            return (int) clamp(Integer.parseInt(p.getProperty(key, Integer.toString(def)).strip()), min, max);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static long clamp(long v, long min, long max) {
        return Math.max(min, Math.min(max, v));
    }
}
