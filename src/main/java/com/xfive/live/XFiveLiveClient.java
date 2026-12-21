package com.xfive.live;

import com.mojang.blaze3d.platform.InputConstants;
import com.xfive.live.config.XFiveConfig;
import com.xfive.live.download.OnlineManager;
import com.xfive.live.gui.ControlCenterScreen;
import com.xfive.live.hud.DynamicIslandHud;
import com.xfive.live.hud.LyricsHud;
import com.xfive.live.hud.MusicHud;
import com.xfive.live.lyrics.LyricsManager;
import com.xfive.live.music.MusicManager;
import com.xfive.live.music.PlaylistManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Entrypoint client X FIVE LIVE.
 * BELUM DIVERIFIKASI terhadap jar Minecraft 26.2 (lihat README).
 */
public final class XFiveLiveClient implements ClientModInitializer {
    public static final String MOD_ID = "xfive-live";
    private static final Identifier UI_SOUND_ID = Identifier.fromNamespaceAndPath(MOD_ID, "ui.notification");
    private static final SoundEvent UI_SOUND = SoundEvent.createVariableRangeEvent(UI_SOUND_ID);
    public static final XFiveConfig CONFIG = new XFiveConfig(FabricLoader.getInstance().getConfigDir());
    public static final MusicManager MUSIC = new MusicManager();
    public static final LyricsManager LYRICS = new LyricsManager();
    /** Kontrol aplikasi Spotify di perangkat ini (login lewat Web API resmi). */
    public static final com.xfive.live.spotify.SpotifyClient SPOTIFY = new com.xfive.live.spotify.SpotifyClient(
            FabricLoader.getInstance().getConfigDir().resolve("xfive-spotify.properties"));
    /** Antrean alert donasi yang tampil di layar. Sumber mana pun cukup memanggil DONATIONS.push(...). */
    public static final com.xfive.live.donate.DonationAlerts DONATIONS = new com.xfive.live.donate.DonationAlerts();
    /** Lagu online tanpa unduhan: pencarian, tangga lagu, antrean. Lagu dimuat ke cache sementara lalu diputar. */
    public static final OnlineManager ONLINE = new OnlineManager(
            XFiveLiveClient::cacheDir,
            com.xfive.live.download.Downloader.DEFAULT_MAX_BYTES, 2, 2, 1500L,
            job -> Minecraft.getInstance().execute(() -> {
                if (job.result == null) {
                    return;
                }
                PlaylistManager.Track t = job.songTitle.isEmpty()
                        ? PlaylistManager.parse(job.result)
                        : new PlaylistManager.Track(job.result, job.songTitle,
                                job.artist.isEmpty() ? "Unknown Artist" : job.artist);
                MUSIC.playOnline(t);
            }));

    static final String SOURCE_FILE = "folder-musik.txt";
    private static final String SOURCE_TEMPLATE = String.join("\n",
            "# Tambahkan folder atau file lagu pribadi, satu per baris.",
            "# Contoh folder: /storage/emulated/0/Music",
            "# Contoh file:   /storage/emulated/0/Download/lagu.mp3",
            "# Baris yang diawali tanda # diabaikan.",
            "");

    /** Membuka tautan di browser/aplikasi bawaan perangkat (misalnya aplikasi Spotify). Diam jika tidak bisa. */
    public static void openLink(String url) {
        try {
            Object os = Class.forName("net.minecraft.Util").getMethod("getPlatform").invoke(null);
            Class<?> type = os.getClass();
            while (!java.lang.reflect.Modifier.isPublic(type.getModifiers()) && type.getSuperclass() != null) {
                type = type.getSuperclass();
            }
            type.getMethod("openUri", String.class).invoke(os, url);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // tidak bisa membuka tautan otomatis
        }
    }

    /** Memutar efek UI untuk membuka/menutup Music Center. */
    public static void playUiSound() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(UI_SOUND, 1.0F));
        }
    }

    /** Folder sementara untuk lagu "Play online". Dikosongkan setiap game mulai. */
    static Path cacheDir() {
        return FabricLoader.getInstance().getGameDir().resolve("xfive-cache");
    }

    /** Folder musik yang sedang dipakai, ditampilkan di menu pengaturan. */
    public static Path musicFolder = null;

    private static KeyMapping hudKey;
    private static KeyMapping lyricsKey;
    private static KeyMapping settingsKey;
    private static KeyMapping musicCenterKey;
    private static PlaylistManager.Track lastTrack;
    private static boolean autoResumeDone = false;

    @Override
    public void onInitializeClient() {
        Registry.register(BuiltInRegistries.SOUND_EVENT, UI_SOUND_ID, UI_SOUND);
        CONFIG.load();
        SPOTIFY.load();
        MUSIC.setRemote(SPOTIFY);
        // lagu hits yang hanya punya cuplikan 30 detik: putar versi penuhnya lewat Spotify jika sudah tersambung
        ONLINE.coverFallback = CONFIG.coverFallback;
        SPOTIFY.setLinkOpener(XFiveLiveClient::openLink);
        ONLINE.setFullPlayer((title, artist) -> {
            var res = SPOTIFY.playFull(title, artist);
            if (res.played()) {
                Minecraft.getInstance().execute(() -> MUSIC.setRemoteMode(true));
            }
            return res;
        });
        com.xfive.live.download.CacheCleaner.purge(cacheDir());
        com.xfive.live.config.DeviceInfo.detectAsync(FabricLoader.getInstance().getGameDir());
        reloadMusic();
        ensureLyricsFolder();
        MUSIC.setVolume(CONFIG.defaultVolume);
        MUSIC.setRepeatMode(CONFIG.repeatMode);
        MUSIC.setShuffle(CONFIG.shuffle);
        MUSIC.setOnlineQueue(ONLINE);

        KeyMapping.Category category =
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        hudKey = register("key.xfive.hud", GLFW.GLFW_KEY_F8, category);
        lyricsKey = register("key.xfive.lyrics", GLFW.GLFW_KEY_F9, category);
        settingsKey = register("key.xfive.settings", GLFW.GLFW_KEY_RIGHT_SHIFT, category);
        // Satu pintasan terpadu: buka daftar lagu, pemutar, dan pengaturan audio sekaligus.
        musicCenterKey = register("key.xfive.music_center", GLFW.GLFW_KEY_F6, category);

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "overlay"),
                (graphics, delta) -> {
                    if (!CONFIG.enableMod || !CONFIG.showHud) {
                        return;
                    }
                    if (CONFIG.dynamicIsland) {
                        DynamicIslandHud.render(graphics);
                    } else {
                        MusicHud.render(graphics);
                    }
                    LyricsHud.render(graphics);
                    com.xfive.live.hud.DonationHud.render(graphics);
                });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> onTick());
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            MUSIC.shutdown();
            ONLINE.shutdown();
            SPOTIFY.shutdown();
        });
    }

    /**
     * Memuat daftar lagu dari folder default (xfive-music) dan folder-musik.txt saat startup.
     * Menu pengaturan memakai refreshMusic() agar daftar diperbarui tanpa menghentikan musik.
     */
    public static int reloadMusic() {
        // Folder default dibuat otomatis agar bisa langsung diisi lagu.
        Path folder = CONFIG.musicFolder.isBlank()
                ? FabricLoader.getInstance().getGameDir().resolve("xfive-music")
                : Path.of(CONFIG.musicFolder.strip());
        try {
            Files.createDirectories(folder);
        } catch (IOException ignored) {
            // folder tidak bisa dibuat, status akan menampilkan folder kosong
        }
        musicFolder = folder;
        return MUSIC.setSources(musicSources(folder));
    }

    /**
     * Sumber musik: folder default ditambah setiap baris di folder-musik.txt.
     * File daftar dibuat otomatis berisi petunjuk jika belum ada.
     */
    static List<Path> musicSources(Path defaultDir) {
        List<Path> out = new ArrayList<>();
        out.add(defaultDir);
        Path list = defaultDir.resolve(SOURCE_FILE);
        try {
            if (!Files.exists(list)) {
                Files.writeString(list, SOURCE_TEMPLATE, StandardCharsets.UTF_8);
                return out;
            }
            for (String line : Files.readAllLines(list, StandardCharsets.UTF_8)) {
                String s = line.strip();
                if (s.isEmpty() || s.startsWith("#")) {
                    continue;
                }
                try {
                    out.add(Path.of(s));
                } catch (RuntimeException badPath) {
                    // path tidak valid, lewati baris ini
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // daftar tidak bisa dibaca, pakai folder default saja
        }
        return out;
    }

    /**
     * Memperbarui daftar lagu tanpa perlu restart dan tanpa menghentikan musik.
     * Dipanggil otomatis saat menu dibuka.
     */
    public static int refreshMusic() {
        Path folder = CONFIG.musicFolder.isBlank()
                ? FabricLoader.getInstance().getGameDir().resolve("xfive-music")
                : Path.of(CONFIG.musicFolder.strip());
        try {
            Files.createDirectories(folder);
        } catch (IOException ignored) {
            // folder tidak bisa dibuat, daftar tetap dibaca dari folder lain
        }
        musicFolder = folder;
        return MUSIC.refresh(musicSources(folder));
    }

    /** Memutar lagu Library nomor i dan melupakan antrean online. */
    public static void playLocal(int index) {
        ONLINE.stopOnline();
        MUSIC.playIndex(index);
    }

    /** Mode ulang berikutnya (mati, semua, satu), disimpan ke config. */
    public static void cycleRepeat() {
        CONFIG.repeatMode = MUSIC.cycleRepeat();
        CONFIG.save();
    }

    public static void toggleShuffle() {
        CONFIG.shuffle = MUSIC.toggleShuffle();
        CONFIG.save();
    }

    /** Mengembalikan ukuran Dynamic Island ke bawaan. */
    public static void resetIslandSize() {
        CONFIG.islandW = 220;
        CONFIG.islandH = 84;
        CONFIG.save();
    }

    public static void cycleIslandColor() {
        CONFIG.islandColor = (CONFIG.islandColor + 1) % DynamicIslandHud.COLOR_NAMES.length;
        CONFIG.save();
    }

    public static void toggleIslandShowPaused() {
        CONFIG.islandShowPaused = !CONFIG.islandShowPaused;
        CONFIG.save();
    }

    /** Beralih antara tampilan kartu lengkap dan pil kecil. */
    public static void toggleIslandCard() {
        CONFIG.islandCard = !CONFIG.islandCard;
        CONFIG.save();
    }

    /**
     * Menambah folder atau file lagu ke folder-musik.txt dari dalam game.
     * Mengembalikan pesan hasil untuk ditampilkan di status.
     */
    public static String addSource(String raw) {
        String path = raw == null ? "" : raw.replace("\"", "").strip();
        if (path.isEmpty()) {
            return "Isi path lagu dulu.";
        }
        Path p;
        try {
            p = Path.of(path);
        } catch (RuntimeException badPath) {
            return "Path tidak valid.";
        }
        if (!Files.exists(p)) {
            return "Path tidak ditemukan.";
        }
        if (Files.isRegularFile(p) && !PlaylistManager.isSupported(p)) {
            return "File harus MP3, OGG, atau WAV.";
        }
        Path folder = musicFolder == null
                ? FabricLoader.getInstance().getGameDir().resolve("xfive-music") : musicFolder;
        Path list = folder.resolve(SOURCE_FILE);
        try {
            Files.createDirectories(folder);
            if (!Files.exists(list)) {
                Files.writeString(list, SOURCE_TEMPLATE, StandardCharsets.UTF_8);
            }
            for (String line : Files.readAllLines(list, StandardCharsets.UTF_8)) {
                if (line.strip().equals(path)) {
                    return "Path ini sudah ada di daftar.";
                }
            }
            String existing = Files.readString(list, StandardCharsets.UTF_8);
            String lead = existing.isEmpty() || existing.endsWith("\n") ? "" : "\n";
            Files.writeString(list, lead + path + "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        } catch (IOException e) {
            return "Gagal menyimpan daftar: " + e.getMessage();
        }
        int n = refreshMusic();
        return "Ditambahkan. Sekarang ada " + n + " lagu.";
    }

    private static KeyMapping register(String name, int key, KeyMapping.Category category) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping(name, InputConstants.Type.KEYSYM, key, category));
    }

    private static void onTick() {
        while (settingsKey.consumeClick()) {
            Minecraft.getInstance().setScreenAndShow(new ControlCenterScreen());
        }
        while (hudKey.consumeClick()) {
            CONFIG.showHud = !CONFIG.showHud;
            CONFIG.save();
        }
        while (lyricsKey.consumeClick()) {
            CONFIG.enableLyrics = !CONFIG.enableLyrics;
            CONFIG.save();
        }

        while (musicCenterKey.consumeClick()) {
            Minecraft.getInstance().setScreenAndShow(ControlCenterScreen.audio());
        }

        DynamicIslandHud.onTick();

        if (CONFIG.enableMusic) {
            if (CONFIG.autoResume && !autoResumeDone) {
                autoResumeDone = true;
                if (MUSIC.playlist().size() > 0) {
                    MUSIC.playCurrent();
                }
            }
            MUSIC.tick();
        }
        syncLyrics();
    }

    /** Keterangan singkat status lirik untuk lagu yang sedang diputar (ditampilkan di Now Playing). */
    private static volatile String lyricsNote = "";
    /** true selama lirik dari file masih harus dicocokkan dengan durasi lagu. */
    private static boolean lrcCheckPending;

    public static String lyricsNote() {
        return lyricsNote;
    }

    /**
     * Memasang lirik hanya saat lagu berganti, bukan tiap tick. Urutan: file .lrc buatan sendiri, lalu unduhan
     * lrclib yang durasinya cocok. Lirik yang tidak pasti sinkron TIDAK dipakai (lebih baik kosong daripada meleset).
     */
    private static void syncLyrics() {
        PlaylistManager.Track track = MUSIC.currentTrack();
        if (track != lastTrack) {
            lastTrack = track;
            lyricsGeneration++;
            lrcCheckPending = false;
            clearLyricChoices();
            if (track == null) {
                LYRICS.clear();
                lyricsNote = "";
            } else if (ONLINE.nowSong() != null && MUSIC.isOnlineTrack(track) && ONLINE.nowSong().isPreview()) {
                LYRICS.clear();
                lyricsNote = "Preview 30 s: lyrics cannot be synced to a short clip (full songs and your own files get lyrics).";
            } else {
                Path lrc = findLrc(track);
                if (lrc != null && LYRICS.loadFile(lrc)) {
                    boolean mine = LYRICS.isManual();
                    lrcCheckPending = !mine;
                    lyricsNote = mine ? "Lyrics chosen by you" : "Lyrics from file";
                } else {
                    LYRICS.clear();
                    if (CONFIG.autoLyrics) {
                        lyricsNote = "Looking for synced lyrics...";
                        fetchLyricsAsync(track, lyricsGeneration);
                    } else {
                        lyricsNote = "Auto lyrics is off";
                    }
                }
            }
        }
        // lirik dari file yang jelas melewati akhir lagu = versi lain, buang lalu cari yang cocok
        if (lrcCheckPending && MUSIC.durationMs() > 0L) {
            lrcCheckPending = false;
            if (com.xfive.live.lyrics.LyricsPicker.clearlyWrong(LYRICS.lines(), MUSIC.durationMs())) {
                LYRICS.clear();
                if (CONFIG.autoLyrics && lastTrack != null) {
                    lyricsNote = "Lyrics file did not match this song. Looking for the right one...";
                    fetchLyricsAsync(lastTrack, lyricsGeneration);
                } else {
                    lyricsNote = "Lyrics file did not match this song, so it is hidden.";
                }
            }
        }
        // hasil unduhan dipasang di thread game, hanya jika lagunya masih sama
        PendingLyrics ready = pendingLyrics;
        if (ready != null) {
            pendingLyrics = null;
            if (ready.generation == lyricsGeneration) {
                LYRICS.load(ready.text);
                lyricsNote = LYRICS.isEstimated() ? "Lyrics found, timing estimated. Use the +/- next to the player to adjust."
                        : "Synced lyrics found";
                MUSIC.setStatus("Lirik ditemukan.");
            }
        }
    }

    private record PendingLyrics(int generation, String text) {
    }

    private static volatile PendingLyrics pendingLyrics;
    private static volatile int lyricsGeneration;
    private static final java.util.concurrent.ExecutorService LYRICS_POOL =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "xfive-lyrics");
                t.setDaemon(true);
                return t;
            });

    /** Menunggu sampai durasi lagu diketahui (dekode selesai), maksimal 10 detik. 0 jika tidak pernah diketahui. */
    private static long waitForDuration(int generation) {
        for (int i = 0; i < 100 && generation == lyricsGeneration; i++) {
            long d = MUSIC.durationMs();
            if (d > 0L) {
                return d;
            }
            try {
                Thread.sleep(100L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return 0L;
            }
        }
        return 0L;
    }

    private static void fetchLyricsAsync(PlaylistManager.Track track, int generation) {
        LYRICS_POOL.execute(() -> {
            long dur = waitForDuration(generation);
            if (generation != lyricsGeneration) {
                return;
            }
            if (dur <= 0L) {
                lyricsNote = "Song length unknown, so lyrics cannot be matched.";
                return;
            }
            com.xfive.live.lyrics.LrclibFetcher.Result found =
                    com.xfive.live.lyrics.LyricsFinder.find(track.artist(), track.title(), dur, CONFIG.betterLyrics,
                            CONFIG.moreLyricSources, CONFIG.lyricsEstimate);
            if (generation != lyricsGeneration) {
                return;
            }
            String text = found.text();
            if (text == null) {
                lyricsNote = found.reason().isEmpty() ? "No synced lyrics found for this song." : found.reason();
                return;
            }
            boolean estimated = com.xfive.live.lyrics.PlainLyrics.isEstimated(text);
            if (!estimated) { // lirik perkiraan tidak disimpan, supaya versi bersinkron asli bisa menggantikannya nanti
                try {
                    Path dir = FabricLoader.getInstance().getGameDir().resolve(LYRICS_FOLDER);
                    Files.createDirectories(dir);
                    Files.writeString(dir.resolve(
                            com.xfive.live.lyrics.LrclibFetcher.fileStem(track.artist(), track.title()) + ".lrc"),
                            text, StandardCharsets.UTF_8);
                } catch (IOException | RuntimeException ignored) {
                    // gagal menyimpan cache, lirik tetap ditampilkan untuk lagu ini
                }
            }
            pendingLyrics = new PendingLyrics(generation, text);
        });
    }

    // ---- pilih lirik sendiri dari daftar lrclib ----

    /** Pilihan lirik untuk lagu yang sedang diputar (diisi di thread latar, dibaca oleh layar pengaturan). */
    private static volatile java.util.List<com.xfive.live.lyrics.LyricsChoices.Option> lyricChoices = java.util.List.of();
    private static volatile String lyricChoiceNote = "";
    private static volatile boolean lyricChoiceBusy;
    private static volatile int lyricChoiceVersion;
    private static final java.util.concurrent.ExecutorService CHOICE_POOL =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "xfive-lyric-choices");
                t.setDaemon(true);
                return t;
            });

    public static java.util.List<com.xfive.live.lyrics.LyricsChoices.Option> lyricChoices() {
        return lyricChoices;
    }

    public static String lyricChoiceNote() {
        return lyricChoiceNote;
    }

    public static boolean lyricChoiceBusy() {
        return lyricChoiceBusy;
    }

    /** Naik setiap kali daftar pilihan berubah, supaya layar membangun ulang barisnya. */
    public static int lyricChoiceVersion() {
        return lyricChoiceVersion;
    }

    private static void clearLyricChoices() {
        lyricChoices = java.util.List.of();
        lyricChoiceNote = "";
        lyricChoiceBusy = false;
        lyricChoiceVersion++;
    }

    /** Cari daftar lirik lrclib untuk lagu ini (lagu offline maupun online) supaya bisa dipilih sendiri. */
    public static void findLyricChoices() {
        PlaylistManager.Track track = MUSIC.currentTrack();
        if (track == null) {
            lyricChoiceNote = "Play a song first.";
            lyricChoiceVersion++;
            return;
        }
        if (lyricChoiceBusy) {
            return;
        }
        final int generation = lyricsGeneration;
        final long dur = MUSIC.durationMs();
        lyricChoiceBusy = true;
        lyricChoiceNote = "Searching lrclib...";
        lyricChoices = java.util.List.of();
        lyricChoiceVersion++;
        CHOICE_POOL.execute(() -> {
            com.xfive.live.lyrics.LrclibFetcher.Candidates got =
                    com.xfive.live.lyrics.LrclibFetcher.candidates(track.artist(), track.title());
            if (generation != lyricsGeneration) {
                return; // lagu sudah berganti, hasil ini tidak relevan lagi
            }
            java.util.List<com.xfive.live.lyrics.LyricsChoices.Option> opts =
                    com.xfive.live.lyrics.LyricsChoices.rank(got.list(), track.title(), track.artist(), dur);
            lyricChoices = opts;
            lyricChoiceNote = opts.isEmpty()
                    ? (got.reason().isEmpty() ? "No synced lyrics on lrclib for this song." : got.reason())
                    : "Tap one to use it. Closest length first. Use Lyrics sync to fix small delays.";
            lyricChoiceBusy = false;
            lyricChoiceVersion++;
        });
    }

    /** Pakai pilihan ini untuk lagu yang sedang diputar dan simpan supaya diingat di lain waktu. */
    public static void applyLyricChoice(com.xfive.live.lyrics.LyricsChoices.Option option) {
        PlaylistManager.Track track = MUSIC.currentTrack();
        if (track == null || option == null || option.synced() == null) {
            return;
        }
        String text = com.xfive.live.lyrics.LyricsChoices.mark(option.synced());
        lyricsGeneration++; // batalkan pencarian otomatis yang masih jalan
        pendingLyrics = null;
        lrcCheckPending = false;
        LYRICS.load(text);
        lyricsNote = "Lyrics chosen by you";
        MUSIC.setStatus("Lirik dipilih.");
        try {
            Path file = manualLrc(track);
            Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ignored) {
            // gagal menyimpan, lirik tetap dipakai untuk lagu ini
        }
    }

    /** Hapus pilihan sendiri untuk lagu ini lalu cari lagi secara otomatis. */
    public static void resetLyricChoice() {
        PlaylistManager.Track track = MUSIC.currentTrack();
        if (track == null) {
            return;
        }
        try {
            Files.deleteIfExists(manualLrc(track));
        } catch (IOException | RuntimeException ignored) {
            // tidak bisa dihapus, abaikan
        }
        LYRICS.clear();
        lastTrack = null; // memaksa syncLyrics() memasang ulang lirik lagu ini
    }

    /** File lirik pilihan sendiri untuk lagu ini (tidak menimpa file .lrc buatan sendiri). */
    static Path manualLrc(PlaylistManager.Track track) {
        return FabricLoader.getInstance().getGameDir().resolve(LYRICS_FOLDER)
                .resolve(stemOf(track.path()) + ".manual.lrc");
    }

    /** Folder lirik buatan sendiri: taruh file .lrc di sini dengan nama sama seperti lagu. */
    static final String LYRICS_FOLDER = "xfive-lirik";
    private static final String LYRICS_README = String.join("\n",
            "Taruh file lirik .lrc di folder ini.",
            "Nama file harus sama dengan nama lagu, contoh:",
            "  lagu  : Adele - Hello.mp3",
            "  lirik : Adele - Hello.lrc",
            "Lirik yang diletakkan di samping file lagu juga dibaca.",
            "");

    /** Membuat folder lirik dan petunjuknya jika belum ada. */
    static void ensureLyricsFolder() {
        try {
            Path dir = FabricLoader.getInstance().getGameDir().resolve(LYRICS_FOLDER);
            Files.createDirectories(dir);
            Path readme = dir.resolve("BACA-DULU.txt");
            if (!Files.exists(readme)) {
                Files.writeString(readme, LYRICS_README, StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException ignored) {
            // folder lirik tidak bisa dibuat, lirik dari samping lagu tetap bisa dipakai
        }
    }

    /** Mencari .lrc: di samping file lagu dulu, lalu di folder xfive-lirik. Null jika tidak ada. */
    static Path findLrc(PlaylistManager.Track track) {
        Path chosen = manualLrc(track);
        if (chosen != null && Files.isRegularFile(chosen)) {
            return chosen;
        }
        Path beside = lrcFor(track.path());
        if (Files.isRegularFile(beside)) {
            return beside;
        }
        Path dir = FabricLoader.getInstance().getGameDir().resolve(LYRICS_FOLDER);
        String stem = stemOf(track.path());
        String byArtist = track.artist() + " - " + track.title();
        for (String name : new String[] {stem, byArtist}) {
            try {
                Path candidate = dir.resolve(name + ".lrc");
                if (Files.isRegularFile(candidate)) {
                    return candidate;
                }
            } catch (RuntimeException invalidName) {
                // nama tidak valid sebagai path, coba berikutnya
            }
        }
        return null;
    }

    private static String stemOf(Path audio) {
        String n = audio.getFileName().toString();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    static Path lrcFor(Path audio) {
        String s = audio.toString();
        int dot = s.lastIndexOf('.');
        return Path.of((dot > 0 ? s.substring(0, dot) : s) + ".lrc");
    }
}
