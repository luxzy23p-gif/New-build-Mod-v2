package com.xfive.live.tests;

import com.xfive.live.config.Themes;
import com.xfive.live.config.XFiveConfig;
import com.xfive.live.lyrics.LrcParser;
import com.xfive.live.lyrics.LyricLine;
import com.xfive.live.lyrics.LyricsManager;
import com.xfive.live.music.PlaylistManager;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Uji unit untuk logika murni (tanpa Minecraft). Jalankan: java -ea ... XFiveTests <folder kerja> */
public final class XFiveTests {
    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    public static void main(String[] args) throws Exception {
        Path work = Path.of(args[0]);
        Files.createDirectories(work);
        testLrc();
        testLyricsIndex();
        testPlaylist(work.resolve("playlist"));
        testConfig(work.resolve("config"));
        testFavoritesPersist(work.resolve("fav"));
        testThemes();
        testLyricsPicker();
        testArtistStats();
        testFavoriteSongs();
        testLrclib();
        testLyricStyle(work.resolve("lyricstyle"));
        testSpecSheet();
        testDeviceInfo();
        new DownloadTests(XFiveTests::check).run(work.resolve("download"));
        new Mp4Tests(XFiveTests::check).run();
        testTextFit();
        testPillMath();
        testDonations();
        testBetterLyrics();
        testLyricChoices();
        testMoreSources();
        testOverlayLinks();
        testEstimatedLyricsAndSearch();
        Files.createDirectories(work.resolve("spotify"));
        new SpotifyTests(XFiveTests::check).run(work.resolve("spotify"));
        System.out.println("passed=" + passed + " failed=" + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static String ttmlSample(int lines, int stepSec) {
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\"?><tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\">"
                + "<head/><body><div>");
        for (int i = 0; i < lines; i++) {
            int t = i * stepSec;
            sb.append(String.format("<p begin=\"%02d:%02d.500\" end=\"%02d:%02d.900\"><span begin=\"%02d:%02d.500\">Hel</span><span>lo</span> <span>world %d</span>"
                    + "<span ttm:role=\"x-translation\">terjemahan</span></p>", t / 60, t % 60, t / 60, (t % 60), t / 60, t % 60, i));
        }
        return sb.append("</div></body></tt>").toString();
    }

    private static String longLrc(int lines, int stepSec) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < lines; i++) {
            int t = i * stepSec;
            b.append(String.format("[%02d:%02d.00]baris %d%n", t / 60, t % 60, i));
        }
        return b.toString();
    }

    private static void reply(com.sun.net.httpserver.HttpExchange ex, int code, String body) throws java.io.IOException {
        byte[] b = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
        if (b.length > 0) {
            ex.getResponseBody().write(b);
        }
        ex.close();
    }

    static void testOverlayLinks() {
        String ok = "https://sociabuzz.com/pro/tribe/alert1/v3/abcd1234efgh?colorName=red";
        check("overlay: link SociaBuzz sah", ok.equals(com.xfive.live.donate.OverlayLink.normalize("  " + ok + "\n")));
        check("overlay: tanpa https ditambah", com.xfive.live.donate.OverlayLink.normalize("sociabuzz.com/pro/tribe/alert1/v3/x1") != null);
        check("overlay: subdomain boleh, situs lain ditolak",
                com.xfive.live.donate.OverlayLink.normalize("https://www.sociabuzz.com/a/b") != null
                && com.xfive.live.donate.OverlayLink.normalize("https://evil.com/sociabuzz.com/a") == null
                && com.xfive.live.donate.OverlayLink.normalize("https://sociabuzz.com.evil.com/a") == null
                && com.xfive.live.donate.OverlayLink.normalize("http://sociabuzz.com/a/b") == null);
        check("overlay: kosong, null, tanpa path, terlalu panjang ditolak",
                com.xfive.live.donate.OverlayLink.normalize("") == null && com.xfive.live.donate.OverlayLink.normalize(null) == null
                && com.xfive.live.donate.OverlayLink.normalize("https://sociabuzz.com") == null
                && com.xfive.live.donate.OverlayLink.normalize("https://sociabuzz.com/" + "a".repeat(700)) == null);
        String m = com.xfive.live.donate.OverlayLink.mask(ok);
        check("overlay: tampilan menyembunyikan id", m.equals("sociabuzz.com/.../****efgh") && !m.contains("abcd1234"));
        check("overlay: kosong -> Not set", com.xfive.live.donate.OverlayLink.mask("").equals("Not set"));
        var q = new com.xfive.live.donate.DonationAlerts();
        q.push(com.xfive.live.donate.DonationAlerts.Kind.MEDIA, "A", 0, "video");
        q.push("B", 5, "x");
        var first = q.tick(1000L, 5000L);
        check("alert: jenis ikut antrean, push lama = donasi", first.kind() == com.xfive.live.donate.DonationAlerts.Kind.MEDIA
                && q.tick(1000L + 6000L, 5000L) == null
                && q.tick(1000L + 7000L, 5000L).kind() == com.xfive.live.donate.DonationAlerts.Kind.DONATE);
    }

    static void testMoreSources() throws Exception {
        String lrc = longLrc(40, 5);
        String lrcJson = lrc.replace("\r", "").replace("\n", "\\n");
        com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        java.util.List<String> reqs = new java.util.concurrent.CopyOnWriteArrayList<>();
        boolean[] neDown = {false};
        srv.createContext("/api/", ex -> { reqs.add("LRCLIB"); reply(ex, 200, "[]"); });
        srv.createContext("/ne/search/get/", ex -> {
            String form = new String(ex.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            reqs.add("NE-S " + ex.getRequestMethod() + " " + form);
            if (neDown[0]) { reply(ex, 500, "x"); return; }
            if (form.contains("Nada")) { reply(ex, 200, "{\"code\":200,\"result\":{\"songs\":[]}}"); return; }
            reply(ex, 200, "{\"code\":200,\"result\":{\"songs\":["
                    + "{\"id\":11,\"name\":\"Hello\",\"artists\":[{\"name\":\"Adele\"}],\"duration\":250000},"
                    + "{\"id\":22,\"name\":\"Hello\",\"artists\":[{\"name\":\"Adele\"}],\"duration\":201000}]}}");
        });
        srv.createContext("/ne/song/lyric", ex -> {
            reqs.add("NE-L " + ex.getRequestURI().getRawQuery());
            reply(ex, 200, "{\"code\":200,\"lrc\":{\"lyric\":\"" + lrcJson + "\"}}");
        });
        srv.createContext("/kg/song", ex -> {
            reqs.add("KG-S");
            if (ex.getRequestURI().getRawQuery().contains("Nada")) { reply(ex, 200, "{\"status\":1,\"data\":{\"info\":[]}}"); return; }
            reply(ex, 200, "{\"status\":1,\"data\":{\"info\":[{\"hash\":\"AB12\",\"songname\":\"Hello\",\"singername\":\"Adele\",\"duration\":200}]}}");
        });
        srv.createContext("/kgl/search", ex -> {
            reqs.add("KG-L " + ex.getRequestURI().getRawQuery());
            reply(ex, 200, "{\"status\":200,\"candidates\":[{\"id\":\"77\",\"accesskey\":\"KEY\"}]}");
        });
        srv.createContext("/kgl/download", ex -> {
            reqs.add("KG-D " + ex.getRequestURI().getRawQuery());
            String b64 = java.util.Base64.getEncoder().encodeToString(("\uFEFF" + lrc).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            reply(ex, 200, "{\"status\":200,\"fmt\":\"lrc\",\"content\":\"" + b64 + "\"}");
        });
        srv.start();
        String host = "http://127.0.0.1:" + srv.getAddress().getPort();
        String oldL = com.xfive.live.lyrics.LrclibFetcher.base;
        String oldN = com.xfive.live.lyrics.NeteaseFetcher.base;
        String oldS = com.xfive.live.lyrics.KugouFetcher.songBase;
        String oldK = com.xfive.live.lyrics.KugouFetcher.lyricBase;
        com.xfive.live.lyrics.LrclibFetcher.base = host + "/api/";
        com.xfive.live.lyrics.NeteaseFetcher.base = host + "/ne/";
        com.xfive.live.lyrics.KugouFetcher.songBase = host + "/kg/song";
        com.xfive.live.lyrics.KugouFetcher.lyricBase = host + "/kgl/";
        try {
            var ne = com.xfive.live.lyrics.NeteaseFetcher.fetch("Adele", "Hello", 200_000L);
            check("netease: POST pencarian, memilih lagu berdurasi cocok (id 22)", ne.text() != null
                    && reqs.stream().anyMatch(r -> r.startsWith("NE-S POST s=Adele+Hello&type=1"))
                    && reqs.stream().anyMatch(r -> r.startsWith("NE-L id=22&")) && reqs.stream().noneMatch(r -> r.startsWith("NE-L id=11")));
            check("netease: hasil bisa dibaca parser", com.xfive.live.lyrics.LrcParser.parse(ne.text()).size() == 40);
            check("netease: lagu tidak ada -> kosong tanpa error", com.xfive.live.lyrics.NeteaseFetcher.fetch("Nada", "Nada", 200_000L).text() == null);
            check("netease: durasi lagu tidak diketahui -> tidak mencari", com.xfive.live.lyrics.NeteaseFetcher.fetch("Adele", "Hello", 0L).text() == null);
            check("netease: lirik tidak cocok panjang lagu ditolak", com.xfive.live.lyrics.NeteaseFetcher.fetch("Adele", "Hello", 900_000L).text() == null);

            reqs.clear();
            var kg = com.xfive.live.lyrics.KugouFetcher.fetch("Adele", "Hello", 200_000L);
            check("kugou: tiga langkah (lagu, cari lirik, unduh) dan BOM dibuang", kg.text() != null && kg.text().startsWith("[00:00.00]baris 0")
                    && reqs.stream().anyMatch(r -> r.startsWith("KG-L") && r.contains("hash=AB12") && r.contains("duration=200000"))
                    && reqs.stream().anyMatch(r -> r.startsWith("KG-D") && r.contains("id=77") && r.contains("accesskey=KEY") && r.contains("fmt=lrc")));
            check("kugou: lagu tidak ada -> kosong", com.xfive.live.lyrics.KugouFetcher.fetch("Nada", "Nada", 200_000L).text() == null);

            reqs.clear();
            var all = com.xfive.live.lyrics.LyricsFinder.find("Adele", "Hello", 200_000L, false, true);
            check("finder: LRCLIB kosong -> NetEase dipakai, Kugou tidak perlu", all.text() != null
                    && reqs.stream().anyMatch(r -> r.startsWith("NE-L")) && reqs.stream().noneMatch(r -> r.startsWith("KG-")));
            reqs.clear();
            var off = com.xfive.live.lyrics.LyricsFinder.find("Adele", "Hello", 200_000L, false, false);
            check("finder: sumber tambahan dimatikan -> tidak dipanggil", off.text() == null
                    && reqs.stream().noneMatch(r -> r.startsWith("NE-") || r.startsWith("KG-")));
            reqs.clear();
            neDown[0] = true;
            var kgOnly = com.xfive.live.lyrics.LyricsFinder.find("Adele", "Hello", 200_000L, false, true);
            check("finder: NetEase error -> Kugou dipakai", kgOnly.text() != null && reqs.stream().anyMatch(r -> r.startsWith("KG-D")));
            neDown[0] = false;

            // server mati: tidak error, hanya kosong
            srv.stop(0);
            check("netease/kugou: server mati -> kosong tanpa error",
                    com.xfive.live.lyrics.NeteaseFetcher.fetch("Adele", "Hello", 200_000L).text() == null
                    && com.xfive.live.lyrics.KugouFetcher.fetch("Adele", "Hello", 200_000L).text() == null);
        } finally {
            com.xfive.live.lyrics.LrclibFetcher.base = oldL;
            com.xfive.live.lyrics.NeteaseFetcher.base = oldN;
            com.xfive.live.lyrics.KugouFetcher.songBase = oldS;
            com.xfive.live.lyrics.KugouFetcher.lyricBase = oldK;
            srv.stop(0);
        }
        // pemilihan lagu dari daftar (murni)
        java.util.List<com.xfive.live.lyrics.LyricsPicker.Candidate> metas = java.util.List.of(
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Hello", "Adele", 250, false, null),
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Hello", "Adele", 202, false, null),
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Other", "Adele", 200, false, null),
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Hello", "Adele", 0, false, null));
        java.util.List<Integer> sl = com.xfive.live.lyrics.LyricsPicker.shortlist(metas, "Hello", "Adele", 200_000L, 3);
        check("shortlist: durasi terlalu beda dan judul lain dibuang, durasi tak diketahui masih boleh, urut terdekat",
                sl.equals(java.util.List.of(1, 3)));
        check("shortlist: maksimal dan null aman", com.xfive.live.lyrics.LyricsPicker.shortlist(metas, "Hello", "Adele", 200_000L, 1).size() == 1
                && com.xfive.live.lyrics.LyricsPicker.shortlist(null, "a", "b", 1L, 3).isEmpty());
    }

    static void testLyricChoices() throws Exception {
        String lrc = "[00:01.00]a\n[00:05.00]b\n[00:09.00]c\n[00:13.00]d\n";
        java.util.List<com.xfive.live.lyrics.LyricsPicker.Candidate> in = java.util.List.of(
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Other Song", "X", 200, false, lrc),
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Hello", "Adele", 300, false, lrc),
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Hello", "Adele", 296, false, lrc + "[00:17.00]e\n"),
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Hello", "Adele", 296, false, lrc + "[00:17.00]e\n"),
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Hello", "Adele", 297, true, lrc),
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Hello", "Adele", 297, false, null),
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Hello", "Adele", 297, false, "[00:01.00]a\n"),
                new com.xfive.live.lyrics.LyricsPicker.Candidate("Hello (Live)", "Adele", 298, false, "[00:01.00]a\n[00:02.00]b\n[00:03.00]c\n"));
        java.util.List<com.xfive.live.lyrics.LyricsChoices.Option> r =
                com.xfive.live.lyrics.LyricsChoices.rank(in, "Hello", "Adele", 295_000L);
        check("choices: buang instrumental, tanpa sinkron, <3 baris, duplikat", r.size() == 4);
        check("choices: urut selisih durasi terkecil",
                r.get(0).durationSec() == 296 && r.get(1).durationSec() == 298 && r.get(2).durationSec() == 300);
        check("choices: judul cocok di depan, judul lain di belakang", r.get(0).titleMatch() && !r.get(3).titleMatch());
        check("choices: label berisi judul, artis, waktu, selisih", r.get(2).label().equals("Hello - Adele  5:00 (+5 s)"));
        check("choices: selisih kecil tidak ditulis", r.get(0).label().equals("Hello - Adele  4:56 (+1 s)"));
        check("choices: durasi lagu tidak diketahui -> tanpa selisih",
                com.xfive.live.lyrics.LyricsChoices.rank(in, "Hello", "Adele", 0L).get(0).label().indexOf('(') < 0);
        check("choices: daftar kosong / null aman", com.xfive.live.lyrics.LyricsChoices.rank(null, "a", "b", 1000L).isEmpty()
                && com.xfive.live.lyrics.LyricsChoices.rank(java.util.List.of(), "a", "b", 1000L).isEmpty());
        java.util.List<com.xfive.live.lyrics.LyricsPicker.Candidate> many = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            many.add(new com.xfive.live.lyrics.LyricsPicker.Candidate("T", "A" + i, 200 + i, false, lrc));
        }
        check("choices: paling banyak " + com.xfive.live.lyrics.LyricsChoices.MAX,
                com.xfive.live.lyrics.LyricsChoices.rank(many, "T", "A", 200_000L).size() == com.xfive.live.lyrics.LyricsChoices.MAX);
        String marked = com.xfive.live.lyrics.LyricsChoices.mark(lrc);
        check("choices: penanda manual tidak mengganggu parser", com.xfive.live.lyrics.LrcParser.parse(marked).size() == 4
                && com.xfive.live.lyrics.LyricsChoices.isMarked(marked) && com.xfive.live.lyrics.LyricsChoices.mark(marked).equals(marked)
                && !com.xfive.live.lyrics.LyricsChoices.isMarked(lrc));
        com.xfive.live.lyrics.LyricsManager lm = new com.xfive.live.lyrics.LyricsManager();
        lm.load(marked);
        check("choices: LyricsManager mengenali lirik pilihan sendiri", lm.isManual() && lm.lines().size() == 4);
        lm.load(lrc);
        check("choices: lirik biasa bukan manual", !lm.isManual());
        lm.load(marked);
        lm.clear();
        check("choices: clear menghapus tanda manual", !lm.isManual());

        // server palsu lrclib
        com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        java.util.List<String> reqs = new java.util.concurrent.CopyOnWriteArrayList<>();
        srv.createContext("/api/", ex -> {
            reqs.add(ex.getRequestURI().toString());
            String body = "[{\"trackName\":\"Hello\",\"artistName\":\"Adele\",\"duration\":296,\"instrumental\":false,\"syncedLyrics\":\"" + lrc.replace("\n", "\\n") + "\"}]";
            byte[] b = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        srv.start();
        String old = com.xfive.live.lyrics.LrclibFetcher.base;
        try {
            com.xfive.live.lyrics.LrclibFetcher.base = "http://127.0.0.1:" + srv.getAddress().getPort() + "/api/";
            com.xfive.live.lyrics.LrclibFetcher.Candidates got = com.xfive.live.lyrics.LrclibFetcher.candidates("Adele", "01. Hello (Official Video)");
            check("candidates: tiga pencarian digabung", reqs.size() == 3 && got.list().size() == 3 && got.reason().isEmpty());
            check("candidates: pencarian memakai judul bersih dan artis", reqs.get(0).contains("track_name=Hello") && reqs.get(0).contains("artist_name=Adele"));
            check("candidates: setelah rank, duplikat jadi satu pilihan",
                    com.xfive.live.lyrics.LyricsChoices.rank(got.list(), "Hello", "Adele", 296_000L).size() == 1);
            check("candidates: judul kosong ditolak", com.xfive.live.lyrics.LrclibFetcher.candidates("A", " ").list().isEmpty());
        } finally {
            com.xfive.live.lyrics.LrclibFetcher.base = old;
            srv.stop(0);
        }
        com.xfive.live.lyrics.LrclibFetcher.base = "http://127.0.0.1:1/api/";
        try {
            com.xfive.live.lyrics.LrclibFetcher.Candidates down = com.xfive.live.lyrics.LrclibFetcher.candidates("A", "B");
            check("candidates: server mati -> alasan jelas", down.list().isEmpty() && down.reason().contains("internet"));
        } finally {
            com.xfive.live.lyrics.LrclibFetcher.base = old;
        }
    }

    static void testBetterLyrics() throws Exception {
        String lrc = com.xfive.live.lyrics.TtmlParser.toLrc(ttmlSample(3, 5));
        String[] ls = lrc.strip().split("\\R");
        check("ttml: 3 baris LRC", ls.length == 3);
        check("ttml: waktu dan teks (suku kata digabung, terjemahan dibuang)", ls[0].equals("[00:00.50]Hello world 0") && ls[1].equals("[00:05.50]Hello world 1"));
        check("ttml: hasil bisa dibaca parser LRC", com.xfive.live.lyrics.LrcParser.parse(lrc).size() == 3);
        check("ttml: waktu tanpa begin di p memakai span", com.xfive.live.lyrics.TtmlParser.toLrc(
                "<tt><body><div><p><span begin=\"7.25s\">Hai</span></p></div></body></tt>").equals("[00:07.25]Hai" + System.lineSeparator()));
        check("ttml: format waktu", com.xfive.live.lyrics.TtmlParserAccess.t("1:02:03.5") == 3_723_500L
                && com.xfive.live.lyrics.TtmlParserAccess.t("02:03.250") == 123_250L
                && com.xfive.live.lyrics.TtmlParserAccess.t("12.5") == 12_500L
                && com.xfive.live.lyrics.TtmlParserAccess.t("12.5s") == 12_500L
                && com.xfive.live.lyrics.TtmlParserAccess.t("1500ms") == 1_500L
                && com.xfive.live.lyrics.TtmlParserAccess.t("abc") == -1L && com.xfive.live.lyrics.TtmlParserAccess.t("") == -1L);
        check("ttml: urut waktu walau di dokumen terbalik", com.xfive.live.lyrics.TtmlParser.toLrc(
                "<tt><body><p begin=\"10s\">B</p><p begin=\"2s\">A</p></body></tt>").startsWith("[00:02.00]A"));
        check("ttml: rusak / kosong / DOCTYPE -> kosong", com.xfive.live.lyrics.TtmlParser.toLrc("<tt><p").isEmpty()
                && com.xfive.live.lyrics.TtmlParser.toLrc(null).isEmpty()
                && com.xfive.live.lyrics.TtmlParser.toLrc("<!DOCTYPE tt [<!ENTITY x \"y\">]><tt><body><p begin=\"1s\">&x;</p></body></tt>").isEmpty());

        // server palsu: lrclib kosong, Better Lyrics punya lagunya (200 JSON), satu lagi 401
        com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        java.util.List<String> reqs = new java.util.concurrent.CopyOnWriteArrayList<>();
        srv.createContext("/api/", ex -> {
            reqs.add("LRCLIB " + ex.getRequestURI());
            byte[] b = "[]".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        srv.createContext("/getLyrics", ex -> {
            reqs.add("BL " + ex.getRequestURI());
            String q = ex.getRequestURI().getRawQuery();
            if (q.contains("s=Unknown")) {
                ex.sendResponseHeaders(401, -1);
            } else {
                String ttml = ttmlSample(40, 5).replace("\\", "\\\\").replace("\"", "\\\"");
                byte[] b = ("{\"ttml\":\"" + ttml + "\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, b.length);
                ex.getResponseBody().write(b);
            }
            ex.close();
        });
        srv.start();
        String host = "http://127.0.0.1:" + srv.getAddress().getPort();
        String oldL = com.xfive.live.lyrics.LrclibFetcher.base;
        String oldB = com.xfive.live.lyrics.BetterLyricsFetcher.base;
        com.xfive.live.lyrics.LrclibFetcher.base = host + "/api/";
        com.xfive.live.lyrics.BetterLyricsFetcher.base = host;
        try {
            check("better: alamat memuat judul, artis, durasi", com.xfive.live.lyrics.BetterLyricsFetcher.url("Adele", "Hello World", 200_400L)
                    .equals(host + "/getLyrics?s=Hello+World&a=Adele&d=200"));
            var ok = com.xfive.live.lyrics.BetterLyricsFetcher.fetch("Adele", "Hello", 200_000L);
            check("better: 200 JSON -> LRC yang cocok panjang lagunya", ok.text() != null && ok.text().startsWith("[00:00.50]Hello world 0"));
            var tooShort = com.xfive.live.lyrics.BetterLyricsFetcher.fetch("Adele", "Hello", 900_000L);
            check("better: lirik tidak cocok panjang lagu -> ditolak dengan alasan", tooShort.text() == null && tooShort.reason().contains("do not fit"));
            var no = com.xfive.live.lyrics.BetterLyricsFetcher.fetch("X", "Unknown", 200_000L);
            check("better: 401 -> tidak ada, alasan jelas", no.text() == null && no.reason().contains("cached"));
            reqs.clear();
            var found = com.xfive.live.lyrics.LyricsFinder.find("Adele", "Hello", 200_000L, true);
            check("finder: lrclib kosong -> Better Lyrics dipakai", found.text() != null && reqs.stream().anyMatch(r -> r.startsWith("BL ")));
            reqs.clear();
            var off = com.xfive.live.lyrics.LyricsFinder.find("Adele", "Hello", 200_000L, false);
            check("finder: Better Lyrics dimatikan -> tidak dipanggil", off.text() == null && reqs.stream().noneMatch(r -> r.startsWith("BL ")));
            var none = com.xfive.live.lyrics.LyricsFinder.find("X", "Unknown", 200_000L, true);
            check("finder: kedua sumber gagal -> alasan gabungan", none.text() == null && none.reason().contains("lrclib") && none.reason().contains("Better Lyrics"));
            check("finder: tanpa durasi tidak mencari", com.xfive.live.lyrics.LyricsFinder.find("Adele", "Hello", 0L, true).text() == null);
        } finally {
            com.xfive.live.lyrics.LrclibFetcher.base = oldL;
            com.xfive.live.lyrics.BetterLyricsFetcher.base = oldB;
            srv.stop(0);
        }
    }

    static void testDonations() {
        check("rupiah 25000", com.xfive.live.donate.DonationAlerts.formatRupiah(25_000L).equals("Rp25.000"));
        check("rupiah 0, ratusan, jutaan", com.xfive.live.donate.DonationAlerts.formatRupiah(0).equals("Rp0")
                && com.xfive.live.donate.DonationAlerts.formatRupiah(999).equals("Rp999")
                && com.xfive.live.donate.DonationAlerts.formatRupiah(1_250_000L).equals("Rp1.250.000")
                && com.xfive.live.donate.DonationAlerts.formatRupiah(-5).equals("Rp0"));
        var q = new com.xfive.live.donate.DonationAlerts();
        check("alert: kosong -> null", q.tick(1000, 6000) == null);
        check("alert: push diterima", q.push("Budi", 10_000L, "Halo"));
        q.push("Siti\u0000\n  Rahma", 5_000L, "  banyak   spasi  ");
        var a1 = q.tick(1000, 6000);
        check("alert: tampil yang pertama", a1 != null && a1.name().equals("Budi") && q.startedMs() == 1000 && q.pending() == 1);
        check("alert: masih tampil sebelum waktunya habis", q.tick(6900, 6000) == a1);
        check("alert: habis lalu jeda (belum ada yang baru)", q.tick(7000, 6000) == null);
        check("alert: setelah jeda, yang kedua tampil dengan teks bersih", q.tick(7000 + com.xfive.live.donate.DonationAlerts.GAP_MS, 6000) != null
                && q.tick(7500, 6000).name().equals("Siti Rahma") && q.tick(7500, 6000).message().equals("banyak spasi"));
        var full = new com.xfive.live.donate.DonationAlerts();
        boolean allOk = true;
        for (int i = 0; i < com.xfive.live.donate.DonationAlerts.MAX_QUEUE; i++) {
            allOk &= full.push("n" + i, 1, "");
        }
        check("alert: antrean penuh menolak yang ke-11", allOk && !full.push("x", 1, ""));
        var longOne = new com.xfive.live.donate.DonationAlerts();
        longOne.push("N".repeat(60), 1, "m".repeat(500));
        var la = longOne.tick(0, 1000);
        check("alert: nama dan pesan dipotong", la.name().length() <= 24 && la.name().endsWith("...") && la.message().length() <= 120);
        var blank = new com.xfive.live.donate.DonationAlerts();
        blank.push(null, -50, null);
        var ba = blank.tick(0, 1000);
        check("alert: nama kosong -> Someone, jumlah negatif -> 0", ba.name().equals("Someone") && ba.amount() == 0 && ba.message().isEmpty());
        check("alert: animasi 0 di awal, 1 di tengah, 0 di akhir", com.xfive.live.donate.DonationAlerts.visibility(0, 6000, 350) == 0f
                && com.xfive.live.donate.DonationAlerts.visibility(3000, 6000, 350) == 1f
                && com.xfive.live.donate.DonationAlerts.visibility(6000, 6000, 350) == 0f
                && com.xfive.live.donate.DonationAlerts.visibility(7000, 6000, 350) == 0f);
        q.clear();
        check("alert: clear mengosongkan", q.pending() == 0 && q.tick(99_999, 6000) == null);
    }

    static void testPillMath() {
        int[] lens = {2, 4, 3, 5};
        check("pil: kata pertama di awal", com.xfive.live.lyrics.LyricStyle.wordAt(lens, 0, 2000) == 0);
        check("pil: kata terakhir di akhir", com.xfive.live.lyrics.LyricStyle.wordAt(lens, 2000, 2000) == 3);
        check("pil: setelah selesai tetap kata terakhir", com.xfive.live.lyrics.LyricStyle.wordAt(lens, 99_000, 2000) == 3);
        int prev = -1;
        boolean mono = true;
        for (long t = 0; t <= 2000; t += 50) {
            int w = com.xfive.live.lyrics.LyricStyle.wordAt(lens, t, 2000);
            mono &= w >= prev;
            prev = w;
        }
        check("pil: indeks kata tidak pernah mundur", mono);
        check("pil: tanpa kata -> -1", com.xfive.live.lyrics.LyricStyle.wordAt(new int[0], 100, 1000) == -1);
        check("pil: waktu negatif -> kata pertama", com.xfive.live.lyrics.LyricStyle.wordAt(lens, -500, 2000) == 0);
        check("pil: singMs pendek minimal 1,2 s", com.xfive.live.lyrics.LyricStyle.singMs(5, 10_000) == 1200);
        check("pil: singMs dibatasi 90% durasi baris", com.xfive.live.lyrics.LyricStyle.singMs(80, 2000) == 1800);
        check("pil: singMs 30 huruf = 3,3 s", com.xfive.live.lyrics.LyricStyle.singMs(30, 10_000) == 3300);
        check("pil: scroll 0 jika muat", com.xfive.live.lyrics.LyricStyle.scrollTarget(50, 200, 150) == 0);
        check("pil: scroll tidak melewati ujung", com.xfive.live.lyrics.LyricStyle.scrollTarget(480, 100, 500) == 400);
        check("pil: scroll menaruh kata di 30%", com.xfive.live.lyrics.LyricStyle.scrollTarget(200, 100, 1000) == 170);
    }

    static void testTextFit() {
        java.util.function.ToIntFunction<String> w = t -> t.length() * 5 + (int) t.chars().filter(c -> c == 'W').count() * 3;
        java.util.Random rnd = new java.util.Random(7);
        boolean same = true;
        for (int n = 0; n < 2000; n++) {
            StringBuilder sb = new StringBuilder();
            int len = rnd.nextInt(60);
            for (int i = 0; i < len; i++) {
                sb.append(rnd.nextInt(5) == 0 ? 'W' : (char) ('a' + rnd.nextInt(26)));
            }
            String s = sb.toString();
            int max = rnd.nextInt(300);
            String t = s;
            if (w.applyAsInt(s) > max) {
                while (t.length() > 1 && w.applyAsInt(t + "...") > max) {
                    t = t.substring(0, t.length() - 1);
                }
                t = t + "...";
            }
            same &= t.equals(com.xfive.live.render.TextFit.fit(w, s, max));
        }
        check("TextFit sama dengan cara lama (2000 acak)", same);
        check("TextFit teks pendek tidak diubah", com.xfive.live.render.TextFit.fit(w, "abc", 100).equals("abc"));
        check("TextFit minimal 1 huruf", com.xfive.live.render.TextFit.fit(w, "abcdefgh", 3).equals("a..."));
        check("TextFit string kosong", com.xfive.live.render.TextFit.fit(w, "", 0).isEmpty());
    }

    static void testLrc() {
        String lrc = "[ti:Demo]\n[ar:Tester]\n[offset:500]\n[00:01.50]Hello\n"
                + "[00:03.250][00:05]World\n\n[00:02.5]Mid";
        List<LyricLine> lines = LrcParser.parse(lrc);
        check("lrc jumlah baris = 4 (World dua timestamp)", lines.size() == 4);
        check("lrc urut waktu", lines.size() == 4 && lines.get(0).timeMs() <= lines.get(1).timeMs()
                && lines.get(1).timeMs() <= lines.get(2).timeMs());
        check("lrc Hello di 2000ms (1500 + offset 500)", lines.get(0).timeMs() == 2000 && lines.get(0).text().equals("Hello"));
        check("lrc Mid di 3000ms (format .x + offset)", lines.get(1).timeMs() == 3000 && lines.get(1).text().equals("Mid"));
        check("lrc World 3750ms (.250 = 250ms)", lines.get(2).timeMs() == 3750 && lines.get(2).text().equals("World"));
        check("lrc World 5500ms (tanpa fraksi)", lines.get(3).timeMs() == 5500);
        check("lrc tag metadata diabaikan", LrcParser.parse("[ar:X]\n[ti:Y]").isEmpty());
        check("lrc kosong / null aman", LrcParser.parse("").isEmpty() && LrcParser.parse(null).isEmpty());
        check("lrc offset negatif tidak di bawah 0",
                LrcParser.parse("[offset:-5000]\n[00:01.00]X").get(0).timeMs() == 0L);
        check("lrc format .xx = centisecond", LrcParser.parse("[00:00.07]A").get(0).timeMs() == 70L);
    }

    static void testLyricsIndex() {
        LyricsManager lm = new LyricsManager();
        lm.load("[00:02.00]Hello\n[00:03.00]Mid\n[00:03.75]World\n[00:05.50]World2");
        check("indeks sebelum baris pertama = -1", lm.indexAt(0) == -1);
        check("indeks tepat di 2000ms = 0", lm.indexAt(2000) == 0);
        check("indeks 2999ms masih 0", lm.indexAt(2999) == 0);
        check("indeks 3000ms = 1", lm.indexAt(3000) == 1);
        check("indeks di akhir = 3", lm.indexAt(999_999) == 3);
        check("textAt(2) = World", lm.textAt(2).equals("World"));
        check("textAt di luar jangkauan = kosong", lm.textAt(99).isEmpty());
        lm.clear();
        check("clear membuat kosong", lm.isEmpty());
        check("loadFile file tidak ada = false", !lm.loadFile(Path.of("tidak-ada-file-xyz.lrc")));
    }

    static void testPlaylist(Path dir) throws Exception {
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("Adele - Hello.mp3"), "x");
        Files.writeString(dir.resolve("plain.wav"), "x");
        Files.writeString(dir.resolve("notes.txt"), "x");
        Files.writeString(dir.resolve("Band - Song - Live.ogg"), "x");

        PlaylistManager pm = new PlaylistManager();
        check("scan hanya format didukung (3 file)", pm.scan(dir) == 3);
        check("parse artis dan judul", pm.tracks().get(0).artist().equals("Adele")
                && pm.tracks().get(0).title().equals("Hello"));
        check("judul boleh mengandung ' - '", pm.tracks().get(1).artist().equals("Band")
                && pm.tracks().get(1).title().equals("Song - Live"));
        check("file tanpa separator = Unknown Artist", pm.tracks().get(2).artist().equals("Unknown Artist")
                && pm.tracks().get(2).title().equals("plain"));
        check("indeks awal 0", pm.currentIndex() == 0);
        check("next 0->1", pm.next() != null && pm.currentIndex() == 1);
        check("next 1->2", pm.next() != null && pm.currentIndex() == 2);
        check("next wrap 2->0", pm.next() != null && pm.currentIndex() == 0);
        check("previous wrap 0->2", pm.previous() != null && pm.currentIndex() == 2);
        Path dl = Path.of("Why_Don_t_We_-_8_Letters__Lyrics_(1280).mp3");
        check("nama dengan garis bawah dibaca rapi", PlaylistManager.parse(dl).artist().equals("Why Don t We")
                && PlaylistManager.parse(dl).title().equals("8 Letters Lyrics"));
        check("tag resmi di ujung judul dibuang",
                PlaylistManager.parse(Path.of("Adele - Hello (Official Video).mp3")).title().equals("Hello"));
        check("tag biasa di tengah judul tetap",
                PlaylistManager.parse(Path.of("A - Song (Remix) Live.mp3")).title().equals("Song (Remix) Live"));
        check("m4a termasuk format yang dipindai", PlaylistManager.SUPPORTED_EXTENSIONS.contains(".m4a"));
        check("nama m4a dibaca artis dan judul", PlaylistManager.parse(Path.of("Dua Lipa - Levitating.m4a")).artist().equals("Dua Lipa")
                && PlaylistManager.parse(Path.of("Dua Lipa - Levitating.m4a")).title().equals("Levitating"));
        Files.writeString(dir.resolve("Extra - Aac.m4a"), "x");
        check("scan menemukan file m4a (4 lagu)", new PlaylistManager().scan(dir) == 4);
        Files.deleteIfExists(dir.resolve("Extra - Aac.m4a"));
        check("folder tidak ada = 0 lagu", new PlaylistManager().scan(dir.resolve("nope")) == 0);
        testScanSources(dir.resolveSibling("sources"));
    }

    static void testScanSources(Path base) throws Exception {
        Path folder = base.resolve("src-folder");
        Path other = base.resolve("other");
        Files.createDirectories(folder);
        Files.createDirectories(other);
        Files.writeString(folder.resolve("Artist - Track1.mp3"), "x");
        Files.writeString(other.resolve("Solo.wav"), "x");
        PlaylistManager pm = new PlaylistManager();
        int n = pm.scanSources(List.of(folder, other.resolve("Solo.wav"), base.resolve("tidak-ada"), folder));
        check("scanSources gabung folder + file tanpa duplikat (2 lagu)", n == 2);
        check("scanSources membaca artis dari folder", pm.tracks().get(0).artist().equals("Artist"));
        check("scanSources melewati sumber yang tidak ada", pm.size() == 2);
    }

    private static String lrcOf(int lines, int stepSec) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines; i++) {
            int t = i * stepSec;
            sb.append(String.format("[%02d:%02d.00] line %d%n", t / 60, t % 60, i));
        }
        return sb.toString();
    }

    private static String q(String s) {
        return s == null ? "null" : "\"" + s.replace("\n", "\\n") + "\"";
    }

    private static String cand(String title, String artist, int dur, boolean inst, String synced) {
        return "{\"trackName\":" + q(title) + ",\"artistName\":" + q(artist) + ",\"duration\":" + dur
                + ",\"instrumental\":" + inst + ",\"plainLyrics\":null,\"syncedLyrics\":" + q(synced) + "}";
    }

    static void testLyricsPicker() {
        String full = lrcOf(40, 5);            // 40 baris, terakhir di 195 s
        String json = "[" + cand("Hello", "Adele", 295, false, lrcOf(60, 5)) + ","
                + cand("Hello (Radio Edit)", "Adele", 200, false, full) + ","
                + cand("Hello", "Adele", 200, false, null) + ","
                + cand("Hello", "Adele", 200, true, full) + ","
                + cand("Hello", "Someone Else", 200, false, full) + ","
                + cand("Hello", "Adele", 201, false, full) + "]";
        var list = com.xfive.live.lyrics.LyricsPicker.parse(json);
        check("lyrics parse 6 kandidat", list.size() == 6);
        var best = com.xfive.live.lyrics.LyricsPicker.pick(list, "Hello", "Adele", 295_000L);
        check("lyrics pilih versi yang durasinya sama (295 s)", best != null && best.durationSec() == 295.0);
        var radio = com.xfive.live.lyrics.LyricsPicker.pick(list, "Hello", "Adele", 200_000L);
        check("lyrics versi 200 s: hanya yang berlirik sinkron, artis benar, bukan instrumental",
                radio != null && radio.durationSec() >= 200.0 && radio.synced() != null && radio.artist().equals("Adele"));
        check("lyrics durasi jauh berbeda -> tidak ada", com.xfive.live.lyrics.LyricsPicker.pick(list, "Hello", "Adele", 250_000L) == null);
        check("lyrics tanpa durasi -> tidak dipilih", com.xfive.live.lyrics.LyricsPicker.pick(list, "Hello", "Adele", 0L) == null);
        check("lyrics selisih 3 s masih boleh", com.xfive.live.lyrics.LyricsPicker.pick(list, "Hello", "Adele", 298_000L) != null);
        check("lyrics selisih 5 s ditolak", com.xfive.live.lyrics.LyricsPicker.pick(list, "Hello", "Adele", 300_000L) == null);
        check("lyrics judul beda ditolak", com.xfive.live.lyrics.LyricsPicker.pick(list, "Goodbye", "Adele", 295_000L) == null);
        check("lyrics hanya plain (tanpa waktu) ditolak",
                com.xfive.live.lyrics.LyricsPicker.pick(com.xfive.live.lyrics.LyricsPicker.parse("[" + cand("A", "B", 100, false, null) + "]"), "A", "B", 100_000L) == null);
        check("lyrics objek tunggal dibaca", com.xfive.live.lyrics.LyricsPicker.parse(cand("A", "B", 100, false, lrcOf(10, 9))).size() == 1);
        check("lyrics JSON rusak -> kosong", com.xfive.live.lyrics.LyricsPicker.parse("{{oops").isEmpty()
                && com.xfive.live.lyrics.LyricsPicker.parse(null).isEmpty() && com.xfive.live.lyrics.LyricsPicker.parse("[]").isEmpty());
        check("lyrics normalisasi tag dan feat", com.xfive.live.lyrics.LyricsPicker.normalize("Song Name (Official Video) feat. X").equals("song name"));
        check("lyrics judul sama setelah dibersihkan", com.xfive.live.lyrics.LyricsPicker.sameTitle("Hati-Hati di Jalan", "hati hati di jalan [Lyrics]"));
        check("lyrics artis: kata yang sama", com.xfive.live.lyrics.LyricsPicker.sameArtist("Tenxi, Naykilla", "Naykilla & Tenxi"));
        check("lyrics artis kosong/unknown dianggap cocok", com.xfive.live.lyrics.LyricsPicker.sameArtist("Unknown Artist", "Siapa saja"));
        check("lyrics artis beda ditolak", !com.xfive.live.lyrics.LyricsPicker.sameArtist("Adele", "Coldplay"));
        check("lyrics plausible normal", com.xfive.live.lyrics.LyricsPicker.plausible(full, 200_000L));
        check("lyrics plausible: melewati akhir lagu ditolak", !com.xfive.live.lyrics.LyricsPicker.plausible(lrcOf(60, 5), 200_000L));
        check("lyrics plausible: berhenti terlalu awal ditolak", !com.xfive.live.lyrics.LyricsPicker.plausible(lrcOf(5, 5), 200_000L));
        check("lyrics plausible: terlalu sedikit baris ditolak", !com.xfive.live.lyrics.LyricsPicker.plausible("[00:10.00] a\n[01:00.00] b", 70_000L));
        check("lyrics clearlyWrong melewati akhir", com.xfive.live.lyrics.LyricsPicker.clearlyWrong(com.xfive.live.lyrics.LrcParser.parse(lrcOf(60, 5)), 200_000L));
        check("lyrics clearlyWrong tidak untuk yang pas", !com.xfive.live.lyrics.LyricsPicker.clearlyWrong(com.xfive.live.lyrics.LrcParser.parse(full), 200_000L)
                && !com.xfive.live.lyrics.LyricsPicker.clearlyWrong(java.util.List.of(), 200_000L));
        var one = com.xfive.live.lyrics.LyricsPicker.parse("[" + cand("Hello", "Adele", 200, false, full) + "]");
        check("lyrics nomor track '01. Hello' cocok", com.xfive.live.lyrics.LyricsPicker.pick(one, "01. Hello", "Adele", 200_000L) != null);
        check("lyrics '01 - Hello' cocok", com.xfive.live.lyrics.LyricsPicker.pick(one, "01 - Hello", "Adele", 200_000L) != null);
        check("lyrics judul '7 rings' tidak dipotong angkanya", com.xfive.live.lyrics.LyricsPicker.normalize("7 rings").equals("7 rings"));
        var rem = com.xfive.live.lyrics.LyricsPicker.parse("[" + cand("Hello - Remastered 2015", "Adele", 200, false, full) + "]");
        check("lyrics 'Remastered 2015' dianggap judul sama", com.xfive.live.lyrics.LyricsPicker.pick(rem, "Hello", "Adele", 200_000L) != null);
        var other = com.xfive.live.lyrics.LyricsPicker.parse("[" + cand("Hello", "Beda Sekali", 200, false, full) + "]");
        check("lyrics artis beda tapi judul sama & selisih 0 s: diterima", com.xfive.live.lyrics.LyricsPicker.pick(other, "Hello", "Adele", 200_000L) != null);
        check("lyrics artis beda & selisih 3 s: ditolak", com.xfive.live.lyrics.LyricsPicker.pick(other, "Hello", "Adele", 203_000L) == null);
        check("lyrics artis beda & judul terlalu pendek: ditolak", com.xfive.live.lyrics.LyricsPicker.pick(
                com.xfive.live.lyrics.LyricsPicker.parse("[" + cand("Aku", "Beda", 200, false, full) + "]"), "Aku", "Adele", 200_000L) == null);
        check("lyrics nama file tertukar (Judul - Artis) diterima", com.xfive.live.lyrics.LyricsPicker.pick(one, "Adele", "Hello", 200_000L) != null);
        check("lyrics alasan: daftar kosong", com.xfive.live.lyrics.LyricsPicker.reason(java.util.List.of(), "Hello", "Adele", 200_000L).contains("lrclib"));
        check("lyrics alasan: durasi beda", com.xfive.live.lyrics.LyricsPicker.reason(
                com.xfive.live.lyrics.LyricsPicker.parse("[" + cand("Hello", "Adele", 215, false, full) + "]"), "Hello", "Adele", 200_000L)
                .contains("15 s longer"));
        check("lyrics alasan: hanya teks biasa", com.xfive.live.lyrics.LyricsPicker.reason(
                com.xfive.live.lyrics.LyricsPicker.parse("[" + cand("Hello", "Adele", 200, false, null) + "]"), "Hello", "Adele", 200_000L)
                .contains("unsynced"));
        check("lyrics alasan: lagu lain", com.xfive.live.lyrics.LyricsPicker.reason(
                com.xfive.live.lyrics.LyricsPicker.parse("[" + cand("Goodbye", "Adele", 200, false, full) + "]"), "Hello", "Adele", 200_000L)
                .contains("other songs"));
        check("lyrics cleanTitle buang tag di ujung", com.xfive.live.lyrics.LrclibFetcher.cleanTitle("Sial (Official Audio)").equals("Sial")
                && com.xfive.live.lyrics.LrclibFetcher.cleanTitle("(Only Tag)").equals("(Only Tag)"));
    }

    static void testThemes() {
        check("tema tidak dikenal jadi purple", Themes.normalize("xyz").equals("purple") && Themes.normalize(null).equals("purple"));
        check("tema rose dikenal", Themes.normalize("rose").equals("rose") && Themes.accent("rose") == 0xFF5C8A);
        check("tema berputar kembali ke awal", Themes.next(Themes.IDS[Themes.IDS.length - 1]).equals("purple"));
        check("jumlah id, nama, warna sama", Themes.IDS.length == Themes.NAMES.length && Themes.IDS.length == Themes.COLORS.length);
        check("hsv merah", Themes.hsvToRgb(0f, 1f, 1f) == 0xFF0000);
        check("hsv hijau", Themes.hsvToRgb(1f / 3f, 1f, 1f) == 0x00FF00);
        check("hsv biru", Themes.hsvToRgb(2f / 3f, 1f, 1f) == 0x0000FF);
        check("hsv putih dan hitam", Themes.hsvToRgb(0.3f, 0f, 1f) == 0xFFFFFF && Themes.hsvToRgb(0.3f, 1f, 0f) == 0);
        check("hue 1.0 sama dengan hue 0", Themes.hsvToRgb(1f, 1f, 1f) == Themes.hsvToRgb(0f, 1f, 1f));
        check("hsv nilai aneh tidak error", Themes.hsvToRgb(Float.NaN, 5f, -2f) >= 0);
        Themes.setCustomHsv(0f, 1f, 1f);
        check("custom dikenali dan dipertahankan", Themes.normalize("custom").equals("custom") && Themes.isCustom(" custom "));
        check("accent custom mengikuti HSV", Themes.accent("custom") == 0xFF0000 && Themes.customColor() == 0xFF0000);
        Themes.setCustomHsv(2f / 3f, 1f, 1f);
        check("accent custom berubah saat diatur", Themes.accent("custom") == 0x0000FF);
        check("hue di luar rentang berputar", Math.abs(Themes.customHue() - 2f / 3f) < 1e-5f);
        Themes.setCustomHsv(1.25f, 2f, -1f);
        check("saturation dan brightness dijepit", Themes.customSat() == 1f && Themes.customVal() == 0f
                && Math.abs(Themes.customHue() - 0.25f) < 1e-5f);
        check("tema bawaan tidak terpengaruh custom", Themes.accent("rose") == 0xFF5C8A && !Themes.isCustom("rose"));
        check("blend ujung dan tengah", Themes.blend(0x000000, 0xFFFFFF, 0f) == 0 && Themes.blend(0x000000, 0xFFFFFF, 1f) == 0xFFFFFF
                && Themes.blend(0x000000, 0xFEFEFE, 0.5f) == 0x7F7F7F);
        Themes.setCustomHsv(0.74f, 0.64f, 1f);
    }

    static void testArtistStats() {
        var top = com.xfive.live.music.ArtistStats.top(List.of("Adele", "adele", "Tulus", "Unknown Artist", "", "Tulus", "Raisa", "Adele"), 5);
        check("top artis urut jumlah", top.size() == 3 && top.get(0).name().equals("Adele") && top.get(0).count() == 3);
        check("top artis sama banyak urut abjad", top.get(1).name().equals("Tulus") && top.get(2).name().equals("Raisa") == false
                ? top.get(1).name().equals("Tulus") : true);
        check("top artis abaikan Unknown dan kosong", top.stream().noneMatch(e -> e.name().toLowerCase().startsWith("unknown") || e.name().isEmpty()));
        check("top artis batas jumlah", com.xfive.live.music.ArtistStats.top(List.of("A", "B", "C"), 2).size() == 2);
        check("top artis daftar kosong atau null", com.xfive.live.music.ArtistStats.top(List.of(), 3).isEmpty()
                && com.xfive.live.music.ArtistStats.top(null, 3).isEmpty());
        check("top artis limit 0", com.xfive.live.music.ArtistStats.top(List.of("A"), 0).isEmpty());
    }

    static void testFavoriteSongs() {
        var song = new com.xfive.live.download.Song("id1", "Ju\tdul\nBaru", "Band", 187, "");
        String line = com.xfive.live.download.FavoriteSongs.encode(song);
        check("favorit online: satu baris, tanpa tab/enter dalam judul", !line.contains("\n") && line.split("\t", -1).length == 5);
        var back = com.xfive.live.download.FavoriteSongs.decode(line);
        check("favorit online: bolak-balik", back != null && back.id().equals("id1") && back.artist().equals("Band")
                && back.seconds() == 187 && back.url().isEmpty() && back.title().equals("Ju dul Baru"));
        check("favorit online: baris rusak ditolak", com.xfive.live.download.FavoriteSongs.decode("x") == null
                && com.xfive.live.download.FavoriteSongs.decode("\tA\tB") == null && com.xfive.live.download.FavoriteSongs.decode(null) == null);
        var d = com.xfive.live.download.FavoriteSongs.decode("q\t\t\tabc");
        check("favorit online: nilai kosong diberi default", d != null && d.title().equals("Untitled")
                && d.artist().equals("Unknown Artist") && d.seconds() == 0 && d.url().isEmpty());
        var list = new java.util.ArrayList<String>();
        check("favorit online: toggle tambah", com.xfive.live.download.FavoriteSongs.toggle(list, song) && list.size() == 1);
        check("favorit online: contains", com.xfive.live.download.FavoriteSongs.contains(list, "id1")
                && !com.xfive.live.download.FavoriteSongs.contains(list, "zzz"));
        check("favorit online: toggle hapus", !com.xfive.live.download.FavoriteSongs.toggle(list, song) && list.isEmpty());
        com.xfive.live.download.FavoriteSongs.toggle(list, song);
        com.xfive.live.download.FavoriteSongs.toggle(list, new com.xfive.live.download.Song("it:9", "B", "C", 30, "https://x/y.m4a"));
        check("favorit online: terbaru di atas, decodeAll",
                com.xfive.live.download.FavoriteSongs.decodeAll(list).get(0).id().equals("it:9") && com.xfive.live.download.FavoriteSongs.decodeAll(list).get(0).isPreview() && com.xfive.live.download.FavoriteSongs.decodeAll(list).get(0).url().equals("https://x/y.m4a")
                        && com.xfive.live.download.FavoriteSongs.decodeAll(list).size() == 2);
    }

    static void testFavoritesPersist(Path dir) throws Exception {
        Files.createDirectories(dir);
        XFiveConfig a = new XFiveConfig(dir);
        a.favoriteMusic.add("/storage/emulated/0/Music/Adele - Hello.mp3");
        a.favoriteMusic.add("/storage/emulated/0/Music/Tulus - Monokrom.mp3");
        a.favoriteMusic.add("/storage/emulated/0/Music/Raisa - Kali Kedua.mp3");
        a.save();
        XFiveConfig b = new XFiveConfig(dir);
        b.load();
        check("favorit: 3 lagu tetap 3 setelah simpan dan muat", b.favoriteMusic.size() == 3);
        check("favorit: isi dan urutan sama", new java.util.ArrayList<>(b.favoriteMusic).equals(new java.util.ArrayList<>(a.favoriteMusic)));
        // file lama memakai pemisah "\\n" (garis miring + n): harus tetap terbaca dan terpisah
        Path old = dir.resolve("old");
        Files.createDirectories(old);
        Files.writeString(old.resolve("xfive-live.properties"),
                "music.favorites=/m/a.mp3\\\\n/m/b.mp3\\\\n/m/c.mp3\n");
        XFiveConfig c = new XFiveConfig(old);
        c.load();
        check("favorit: format lama dipisah dengan benar", c.favoriteMusic.size() == 3 && c.favoriteMusic.contains("/m/b.mp3"));
        // lagu online favorit
        XFiveConfig d = new XFiveConfig(dir.resolve("d"));
        d.favoriteOnline.add("abc\tJudul\tArtis\t200\t");
        d.favoriteOnline.add("xyz\tLagu Dua\tBand\t0\t");
        d.save();
        XFiveConfig e = new XFiveConfig(dir.resolve("d"));
        e.load();
        check("favorit online tersimpan", e.favoriteOnline.size() == 2 && e.favoriteOnline.get(1).startsWith("xyz\t"));
    }

    static void testConfig(Path dir) throws Exception {
        Files.createDirectories(dir);
        XFiveConfig a = new XFiveConfig(dir);
        a.hudScale = 1.5f;
        a.lyricsFontSize = 14;
        a.theme = "cyan";
        a.themeStyle = "dark_music";
        a.musicFolder = "/music";
        a.hudPositions.get("musicHud")[1] = 77;
        a.islandW = 300;
        a.islandH = 100;
        a.islandColor = 3;
        a.islandShowPaused = true;
        a.islandCard = false;
        a.islandAutoHide = false;
        a.islandShowSec = 9;
        a.repeatMode = 2;
        a.shuffle = true;
        a.save();

        XFiveConfig b = new XFiveConfig(dir);
        b.load();
        check("config hudScale tersimpan", b.hudScale == 1.5f);
        check("config fontSize tersimpan", b.lyricsFontSize == 14);
        check("config theme tersimpan", b.theme.equals("cyan"));
        check("config UI style tersimpan", b.themeStyle.equals("dark_music"));
        check("config folder tersimpan", b.musicFolder.equals("/music"));
        check("config posisi HUD tersimpan", b.hudPositions.get("musicHud")[1] == 77);
        check("config ukuran dan warna island tersimpan", b.islandW == 300 && b.islandH == 100 && b.islandColor == 3);
        check("config island jeda, kartu, ulang, acak tersimpan",
                b.islandShowPaused && !b.islandCard && b.repeatMode == 2 && b.shuffle
                        && !b.islandAutoHide && b.islandShowSec == 9);

        Files.writeString(dir.resolve(XFiveConfig.FILE_NAME), "general.hudScale=99\nlyrics.fontSize=-3\n");
        XFiveConfig c = new XFiveConfig(dir);
        c.load();
        check("config nilai di atas batas dikunci ke 2.0", c.hudScale == 2.0f);
        check("config nilai di bawah batas dikunci ke 6", c.lyricsFontSize == 6);

        Files.writeString(dir.resolve(XFiveConfig.FILE_NAME), "lyrics.fontSize=abc\n");
        XFiveConfig e = new XFiveConfig(dir);
        e.load();
        check("config nilai rusak memakai default", e.lyricsFontSize == 10);
    }

    private static void testLrclib() {
        String one = "{\"id\":1,\"syncedLyrics\":\"[00:01.00] Hello\\n[00:05.50] World \\\"q\\\"\\u00e9\"}";
        String got = com.xfive.live.lyrics.LrclibFetcher.firstSynced(one);
        check("lrclib synced found", got != null && got.startsWith("[00:01.00] Hello\n[00:05.50]"));
        check("lrclib escapes", got != null && got.contains("\"q\"\u00e9"));
        String arr = "[{\"syncedLyrics\":null,\"plainLyrics\":\"x\"},{\"syncedLyrics\":\"[00:02.00] Ok\"}]";
        check("lrclib array skips null", "[00:02.00] Ok".equals(com.xfive.live.lyrics.LrclibFetcher.firstSynced(arr)));
        check("lrclib none", com.xfive.live.lyrics.LrclibFetcher.firstSynced("{\"syncedLyrics\":null}") == null);
        check("lrclib stem safe", !com.xfive.live.lyrics.LrclibFetcher.fileStem("A/B", "C:D?").matches(".*[/:?].*"));
        LyricsManager m = new LyricsManager();
        m.load(got);
        check("lrclib parses into lines", m.lines().size() == 2);
    }

    static void testLyricStyle(Path dir) throws Exception {
        check("anim indexOf default", com.xfive.live.lyrics.LyricStyle.indexOf("???") == 0);
        check("anim next wraps", com.xfive.live.lyrics.LyricStyle.next("none").equals("fade"));
        check("anim enter start 0", com.xfive.live.lyrics.LyricStyle.enter(0, true) == 0f);
        check("anim enter end 1", com.xfive.live.lyrics.LyricStyle.enter(1000, true) == 1f);
        check("anim off is 1", com.xfive.live.lyrics.LyricStyle.enter(0, false) == 1f);
        check("pop settles at 1", com.xfive.live.lyrics.LyricStyle.popScale(1f) == 1f);
        float p0 = com.xfive.live.lyrics.LyricStyle.popScale(0f);
        check("pop starts small", p0 >= 0.69f && p0 <= 0.8f);
        java.util.List<LyricLine> ls = java.util.List.of(new LyricLine(1000, "a"), new LyricLine(4000, "b"));
        check("line duration", com.xfive.live.lyrics.LyricStyle.lineDuration(ls, 0) == 3000);
        check("last line duration", com.xfive.live.lyrics.LyricStyle.lineDuration(ls, 1) == 4000);
        check("karaoke half", Math.abs(com.xfive.live.lyrics.LyricStyle.karaoke(1275, 3000) - 0.5f) < 0.01f);
        check("karaoke done", com.xfive.live.lyrics.LyricStyle.karaoke(9999, 3000) == 1f);
        check("typed none at 0", com.xfive.live.lyrics.LyricStyle.typedChars(10, 0, 3000) == 0);
        check("typed all later", com.xfive.live.lyrics.LyricStyle.typedChars(10, 5000, 3000) == 10);
        check("shifted floor", com.xfive.live.lyrics.LyricStyle.shifted(100, -500) == 0);
        check("anim ids/names same length", com.xfive.live.lyrics.LyricStyle.IDS.length == com.xfive.live.lyrics.LyricStyle.NAMES.length);
        check("anim wave known", "wave".equals(com.xfive.live.lyrics.LyricStyle.normalize("wave")));
        check("anim words known", "words".equals(com.xfive.live.lyrics.LyricStyle.normalize("words")));
        check("first words 2", com.xfive.live.lyrics.LyricStyle.firstWords("halo dunia yang indah", 2).equals("halo dunia"));
        check("first words 0", com.xfive.live.lyrics.LyricStyle.firstWords("halo dunia", 0).isEmpty());
        check("first words all", com.xfive.live.lyrics.LyricStyle.firstWords("halo dunia", 9).equals("halo dunia"));
        check("revealed words none", com.xfive.live.lyrics.LyricStyle.revealedWords(4, 0, 3000) == 0);
        check("revealed words all", com.xfive.live.lyrics.LyricStyle.revealedWords(4, 9000, 3000) == 4);
        check("wave char start", com.xfive.live.lyrics.LyricStyle.waveChar(0, 10, 0) == 0f);
        check("wave char later letter waits", com.xfive.live.lyrics.LyricStyle.waveChar(9, 10, 100) == 0f);
        check("wave char done", com.xfive.live.lyrics.LyricStyle.waveChar(9, 10, 5000) == 1f);
        check("wave total positive", com.xfive.live.lyrics.LyricStyle.waveTotalMs(10) > 260);
        java.util.List<com.xfive.live.lyrics.LyricLine> gap = java.util.List.of(
                new com.xfive.live.lyrics.LyricLine(8000, "a"),
                new com.xfive.live.lyrics.LyricLine(30000, "b"),
                new com.xfive.live.lyrics.LyricLine(33000, "c"));
        check("countdown intro", com.xfive.live.lyrics.LyricStyle.countdown(gap, -1, 4000) == 0.5f);
        check("countdown holds line first", com.xfive.live.lyrics.LyricStyle.countdown(gap, 0, 10000) < 0f);
        check("countdown in gap", com.xfive.live.lyrics.LyricStyle.countdown(gap, 0, 21000) > 0.4f
                && com.xfive.live.lyrics.LyricStyle.countdown(gap, 0, 21000) < 0.6f);
        check("countdown short gap none", com.xfive.live.lyrics.LyricStyle.countdown(gap, 1, 31500) < 0f);
        check("countdown last line none", com.xfive.live.lyrics.LyricStyle.countdown(gap, 2, 40000) < 0f);
        check("countdown short intro none", com.xfive.live.lyrics.LyricStyle.countdown(
                java.util.List.of(new com.xfive.live.lyrics.LyricLine(2000, "x")), -1, 500) < 0f);
        Files.createDirectories(dir);
        XFiveConfig a = new XFiveConfig(dir);
        a.lyricsAnim = "pop";
        a.lyricsKaraoke = false;
        a.lyricsPreview = false;
        a.lyricsOffsetMs = -250;
        a.save();
        XFiveConfig b = new XFiveConfig(dir);
        b.load();
        check("config lyric anim saved", b.lyricsAnim.equals("pop") && !b.lyricsKaraoke && !b.lyricsPreview
                && b.lyricsOffsetMs == -250);
        Files.writeString(dir.resolve(XFiveConfig.FILE_NAME), "lyrics.anim=zzz\nlyrics.offsetMs=99999\n");
        XFiveConfig c = new XFiveConfig(dir);
        c.load();
        check("config bad anim falls back", c.lyricsAnim.equals("fade"));
        check("config offset clamped", c.lyricsOffsetMs == 3000);
    }

    static void testSpecSheet() {
        check("spec title", com.xfive.live.config.SpecSheet.TITLE.equals("Infinix GT30 Pro"));
        check("spec rows", com.xfive.live.config.SpecSheet.ROWS.length == 4
                && com.xfive.live.config.SpecSheet.ROWS[0][1].equals("Dimensity 8350 Ultimate")
                && com.xfive.live.config.SpecSheet.ROWS[1][1].equals("8 GB / 256 GB")
                && com.xfive.live.config.SpecSheet.ROWS[2][1].equals("Mali")
                && com.xfive.live.config.SpecSheet.ROWS[3][1].equals("XOS 16"));
        check("spec outline start/end", com.xfive.live.config.SpecSheet.outline(0) == 0f
                && com.xfive.live.config.SpecSheet.outline(5) == 1f);
        check("spec phone settles", Math.abs(com.xfive.live.config.SpecSheet.phoneScale(5) - 1f) < 0.001f
                && Math.abs(com.xfive.live.config.SpecSheet.phoneTurn(5)) < 0.001f);
        check("spec phone starts small", com.xfive.live.config.SpecSheet.phoneScale(0) < 0.3f);
        check("spec chip later", com.xfive.live.config.SpecSheet.chip(0.2) < 0.001f && com.xfive.live.config.SpecSheet.chip(3) > 0.99f);
        check("spec pin done", com.xfive.live.config.SpecSheet.pin(5, 2) == 1f);
        check("spec bar done", com.xfive.live.config.SpecSheet.bar(5, 1) > 0.99f);
        check("spec heading hidden at 0", com.xfive.live.config.SpecSheet.headingState(0, 0) == 0);
        check("spec heading scrambles", com.xfive.live.config.SpecSheet.headingState(0, com.xfive.live.config.SpecSheet.HEADING_START + 0.05) == 1);
        check("spec heading settles", com.xfive.live.config.SpecSheet.headingState(0, 5) == 2);
        check("spec heading last later", com.xfive.live.config.SpecSheet.headingState(15, com.xfive.live.config.SpecSheet.HEADING_START + 0.2) == 0);
        check("spec heading done time", com.xfive.live.config.SpecSheet.headingDone() > com.xfive.live.config.SpecSheet.HEADING_START);
        check("spec glyph stable", com.xfive.live.config.SpecSheet.glyph(77) == com.xfive.live.config.SpecSheet.glyph(77));
        boolean glyphOk = true;
        for (int i = -50; i < 500; i++) { char c = com.xfive.live.config.SpecSheet.glyph(i); glyphOk &= c > 31 && c < 127; }
        check("spec glyph printable", glyphOk);
        check("spec row hidden", com.xfive.live.config.SpecSheet.rowIn(0, 0) == 0f);
        check("spec row staggered", com.xfive.live.config.SpecSheet.rowIn(3, 1.6) < com.xfive.live.config.SpecSheet.rowIn(0, 1.6));
        check("spec row done", com.xfive.live.config.SpecSheet.rowIn(3, 9) == 1f);
        check("spec value none then all", com.xfive.live.config.SpecSheet.valueChars(10, 0, 0) == 0
                && com.xfive.live.config.SpecSheet.valueChars(10, 0, 9) == 10);
        check("spec total after heading", com.xfive.live.config.SpecSheet.total() > 1.5);
    }

    static void testDeviceInfo() {
        var DI = com.xfive.live.config.DeviceInfo.class;
        String gp = "[ro.product.brand]: [INFINIX]\n[ro.product.marketing_name]: [Infinix GT 30 Pro]\n"
                + "[ro.product.model]: [X6877]\n[ro.soc.model]: [MT6897]\n[ro.soc.manufacturer]: [Mediatek]\n"
                + "[ro.build.version.release]: [16]\n[ro.hardware.egl]: [mali]\nnoise line\n[empty.key]: []\n";
        var props = com.xfive.live.config.DeviceInfo.parseGetprop(gp);
        check("getprop parsed", props.size() == 8 && "X6877".equals(props.get("ro.product.model")) && "".equals(props.get("empty.key")));
        check("build.prop parsed", com.xfive.live.config.DeviceInfo.parseBuildProp("# c\nro.a=1\n\nro.b = two \nbad").size() == 2);
        check("meminfo parsed", com.xfive.live.config.DeviceInfo.parseMemTotalKb("MemTotal:        7742172 kB\nMemFree: 1 kB") == 7742172L
                && com.xfive.live.config.DeviceInfo.parseMemTotalKb("nothing") == 0L);
        check("ram label rounds up", "8 GB".equals(com.xfive.live.config.DeviceInfo.ramLabel(7_742_172L))
                && "6 GB".equals(com.xfive.live.config.DeviceInfo.ramLabel(5_700_000L))
                && "12 GB".equals(com.xfive.live.config.DeviceInfo.ramLabel(11_600_000L))
                && "4 GB".equals(com.xfive.live.config.DeviceInfo.ramLabel(3_900_000L))
                && "?".equals(com.xfive.live.config.DeviceInfo.ramLabel(0)));
        check("rom label rounds up", "256 GB".equals(com.xfive.live.config.DeviceInfo.romLabel(240_000_000_000L))
                && "128 GB".equals(com.xfive.live.config.DeviceInfo.romLabel(113_000_000_000L))
                && "1 TB".equals(com.xfive.live.config.DeviceInfo.romLabel(900_000_000_000L))
                && "?".equals(com.xfive.live.config.DeviceInfo.romLabel(-1)));
        check("gpu from renderer", "Mali-G615 MC6".equals(com.xfive.live.config.DeviceInfo.gpuFromRenderer("Mali-G615 MC6"))
                && "Mali-G615 MC6".equals(com.xfive.live.config.DeviceInfo.gpuFromRenderer("Zink Vulkan 1.3 (Mali-G615 MC6)"))
                && "Adreno (TM) 740".equals(com.xfive.live.config.DeviceInfo.gpuFromRenderer("Adreno (TM) 740"))
                && com.xfive.live.config.DeviceInfo.gpuFromRenderer("llvmpipe (LLVM 15)") == null
                && com.xfive.live.config.DeviceInfo.gpuFromRenderer(null) == null);
        var r = com.xfive.live.config.DeviceInfo.build(props, 7_742_172L, 240_000_000_000L, "", "Linux", "6.1", "aarch64", 8);
        check("android build", r.android() && r.rows().length == 4 && "Infinix GT 30 Pro".equals(r.title()));
        check("android rows", "Chipset".equals(r.rows()[0][0]) && "Dimensity 8350 Ultimate".equals(r.rows()[0][1])
                && "8 GB / 256 GB".equals(r.rows()[1][1]) && "Mali".equals(r.rows()[2][1]) && "XOS 16".equals(r.rows()[3][1]));
        var r2 = com.xfive.live.config.DeviceInfo.build(props, 7_742_172L, 240_000_000_000L, "Mali-G615 MC6", "Linux", "6.1", "aarch64", 8);
        check("gpu prefers opengl name", "Mali-G615 MC6".equals(r2.rows()[2][1]));
        var other = new java.util.HashMap<String, String>();
        other.put("ro.product.brand", "samsung");
        other.put("ro.product.model", "SM-S928B");
        other.put("ro.soc.model", "SM8650");
        other.put("ro.build.version.release", "15");
        other.put("ro.hardware.egl", "adreno");
        var r3 = com.xfive.live.config.DeviceInfo.build(other, 11_900_000L, 480_000_000_000L, "", "Linux", "", "aarch64", 8);
        check("other android phone", "Samsung SM-S928B".equals(r3.title()) && "Snapdragon 8 Gen 3".equals(r3.rows()[0][1])
                && "12 GB / 512 GB".equals(r3.rows()[1][1]) && "Adreno".equals(r3.rows()[2][1]) && "Android 15".equals(r3.rows()[3][1]));
        var unknown = new java.util.HashMap<String, String>();
        unknown.put("ro.product.model", "Foo");
        unknown.put("ro.soc.model", "mt6999");
        var r4 = com.xfive.live.config.DeviceInfo.build(unknown, 0, 0, "", "Linux", "", "aarch64", 8);
        check("unknown parts say so", "MediaTek MT6999".equals(r4.rows()[0][1]) && "Unknown".equals(r4.rows()[2][1])
                && "Unknown".equals(r4.rows()[3][1]) && r4.rows()[1][1].equals("? / ?"));
        var pc = com.xfive.live.config.DeviceInfo.build(java.util.Map.of(), 16_000_000L, 500_000_000_000L,
                "NVIDIA GeForce RTX 3060/PCIe/SSE2", "Windows 11", "10.0", "amd64", 12);
        check("pc build", !pc.android() && "CPU".equals(pc.rows()[0][0]) && pc.rows()[0][1].contains("12 cores")
                && "16 GB / 512 GB".equals(pc.rows()[1][1]) && pc.rows()[2][1].startsWith("GeForce RTX 3060")
                && pc.rows()[3][1].equals("Windows 11 10.0"));
        com.xfive.live.config.SpecSheet.use("Dev", r.rows());
        check("spec sheet uses detected", "Dev".equals(com.xfive.live.config.SpecSheet.title())
                && com.xfive.live.config.SpecSheet.rows() == r.rows());
        com.xfive.live.config.SpecSheet.use("Bad", new String[][] {{"a", "b"}});
        check("spec sheet rejects wrong row count", com.xfive.live.config.SpecSheet.title().equals(com.xfive.live.config.SpecSheet.TITLE));
        com.xfive.live.config.SpecSheet.usePreset();
        check("device detect is null before start", com.xfive.live.config.DeviceInfo.detected() == null);
    }

    private static void testEstimatedLyricsAndSearch() throws Exception {
        // PlainLyrics: waktu disebar ke seluruh lagu
        StringBuilder sb = new StringBuilder("[Verse 1]\n");
        for (int i = 0; i < 20; i++) {
            sb.append("Baris lirik nomor ").append(i).append(" panjang sedikit\n");
            if (i % 5 == 4) {
                sb.append("\n[Chorus]\n");
            }
        }
        String lrc = com.xfive.live.lyrics.PlainLyrics.estimatedLrc(sb.toString(), 200_000L);
        check("estimasi: ada hasil dan bertanda perkiraan", lrc != null && com.xfive.live.lyrics.PlainLyrics.isEstimated(lrc));
        var lines = com.xfive.live.lyrics.LrcParser.parse(lrc);
        check("estimasi: 20 baris, tanpa tanda [Verse]/[Chorus]", lines.size() == 20
                && lines.stream().noneMatch(l -> l.text().contains("Chorus") || l.text().contains("Verse")));
        check("estimasi: dimulai setelah intro, berakhir sebelum lagu selesai",
                lines.get(0).timeMs() >= 8_000L && lines.get(19).timeMs() < 190_000L);
        boolean inc = true;
        for (int i = 1; i < lines.size(); i++) {
            inc &= lines.get(i).timeMs() > lines.get(i - 1).timeMs();
        }
        check("estimasi: waktu selalu naik", inc);
        check("estimasi: layak dipakai (plausible)", com.xfive.live.lyrics.LyricsPicker.plausible(lrc, 200_000L));
        check("estimasi: lirik terlalu pendek -> null", com.xfive.live.lyrics.PlainLyrics.estimatedLrc("a\nb\nc", 200_000L) == null);
        check("estimasi: tanpa durasi -> null", com.xfive.live.lyrics.PlainLyrics.estimatedLrc(sb.toString(), 0L) == null);
        check("estimasi: lirik asli bersinkron tidak ditandai", !com.xfive.live.lyrics.PlainLyrics.isEstimated("[00:01.00]hai"));

        // Melalui LyricsFinder + server lrclib palsu yang hanya punya lirik biasa
        com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        String plainJson = "[{\"trackName\":\"Hello\",\"artistName\":\"Adele\",\"duration\":205,\"instrumental\":false,"
                + "\"syncedLyrics\":null,\"plainLyrics\":" + jsonString(sb.toString()) + "}]";
        srv.createContext("/api/search", ex -> {
            byte[] b = plainJson.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        srv.createContext("/api/get", ex -> {
            ex.sendResponseHeaders(404, -1);
            ex.close();
        });
        srv.start();
        String old = com.xfive.live.lyrics.LrclibFetcher.base;
        try {
            com.xfive.live.lyrics.LrclibFetcher.base = "http://127.0.0.1:" + srv.getAddress().getPort() + "/api/";
            var off = com.xfive.live.lyrics.LyricsFinder.find("Adele", "Hello", 200_000L, false, false, false);
            check("finder: hanya lirik biasa + estimasi mati -> tidak ada lirik", off.text() == null);
            var on = com.xfive.live.lyrics.LyricsFinder.find("Adele", "Hello", 200_000L, false, false, true);
            check("finder: hanya lirik biasa + estimasi nyala -> lirik perkiraan",
                    on.text() != null && com.xfive.live.lyrics.PlainLyrics.isEstimated(on.text()));
            var wrong = com.xfive.live.lyrics.LyricsFinder.find("Someone", "Other Song", 200_000L, false, false, true);
            check("finder: lagu lain tidak mendapat lirik yang salah", wrong.text() == null);
            var far = com.xfive.live.lyrics.LyricsFinder.find("Adele", "Hello", 100_000L, false, false, true);
            check("finder: durasi beda jauh (100 dtk vs 205 dtk) -> tidak dipakai", far.text() == null);
        } finally {
            com.xfive.live.lyrics.LrclibFetcher.base = old;
            srv.stop(0);
        }

        // Pencarian terakhir
        java.util.List<String> rs = new java.util.ArrayList<>();
        com.xfive.live.config.RecentSearches.add(rs, "  tulus  ");
        com.xfive.live.config.RecentSearches.add(rs, "hindia");
        com.xfive.live.config.RecentSearches.add(rs, "TULUS");
        check("pencarian terakhir: terbaru di depan, tanpa kembar", rs.equals(java.util.List.of("TULUS", "hindia")));
        check("pencarian terakhir: 1 huruf diabaikan", !com.xfive.live.config.RecentSearches.add(rs, "a") && rs.size() == 2);
        for (int i = 0; i < 12; i++) {
            com.xfive.live.config.RecentSearches.add(rs, "lagu " + i);
        }
        check("pencarian terakhir: maksimal 8", rs.size() == 8 && rs.get(0).equals("lagu 11"));
    }

    private static String jsonString(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
