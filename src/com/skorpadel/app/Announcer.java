package com.skorpadel.app;

/** Menyusun kalimat yang diucapkan setelah poin. */
public class Announcer {
    public static final int LANG_ID = 0, LANG_EN = 1;

    private static String word(int p, int lang) {
        if (lang == LANG_EN) {
            switch (p) { case 0: return "love"; case 1: return "fifteen"; case 2: return "thirty"; default: return "forty"; }
        }
        switch (p) { case 0: return "nol"; case 1: return "lima belas"; case 2: return "tiga puluh"; default: return "empat puluh"; }
    }

    /** Ucapan skor berjalan (tanpa peristiwa game/set). Skor tim servis disebut lebih dulu. */
    public static String score(Match m, String[] names, int lang) {
        boolean en = lang == LANG_EN;
        if (m.isOver()) return "";
        int s = m.currentServer(), r = 1 - s;
        int a = m.points[s], b = m.points[r];
        if (m.tieBreak || m.superTb) {
            if (a == b) return a + (en ? " all" : " sama");
            return a + ", " + b;
        }
        if (a >= 3 && b >= 3) {
            if (a == b) {
                if (m.isGoldenPointNow()) return en ? "Golden point" : "Golden point. Poin penentu";
                if (m.deuceNumber() == 2) return en ? "Forty-five all. Deuce again" : "Empat puluh lima sama. Deuce lagi";
                return en ? "Forty all. Deuce" : "Empat puluh sama. Deuce";
            }
            int lead = m.points[0] > m.points[1] ? 0 : 1;
            return (en ? "Advantage, " : "Advantage, ") + names[lead];
        }
        if (a == b) return word(a, lang) + (en ? " all" : " sama");
        return word(a, lang) + ", " + word(b, lang);
    }

    /** Ucapan setelah satu poin, membandingkan state sebelum dan sesudah. */
    public static String afterPoint(Match before, Match after, int scorer, String[] names, int lang) {
        boolean en = lang == LANG_EN;
        String n = names[scorer];
        if (after.isOver()) {
            return en ? "Game, set and match, " + n + ". " + setsLine(after, lang)
                      : "Pertandingan selesai. " + n + " menang. " + setsLine(after, lang);
        }
        if (after.history.size() > before.history.size()) {
            String t = (en ? "Set, " : "Set untuk ") + n + ". "
                    + (en ? "Sets " : "Set ") + after.sets[0] + ", " + after.sets[1] + ".";
            if (after.superTb) t += en ? " Super tie-break." : " Super tie-break.";
            return t;
        }
        if (after.games[0] + after.games[1] > before.games[0] + before.games[1]) {
            String t = (en ? "Game, " : "Game untuk ") + n + ". " + gamesLine(after, names, lang);
            if (after.tieBreak) t += " Tie-break.";
            return t;
        }
        return score(after, names, lang);
    }

    private static String gamesLine(Match m, String[] names, int lang) {
        boolean en = lang == LANG_EN;
        int g0 = m.games[0], g1 = m.games[1];
        if (g0 == g1) return g0 + (en ? " all." : " sama.");
        int lead = g0 > g1 ? 0 : 1;
        return names[lead] + (en ? " leads " : " unggul ") + Math.max(g0, g1) + ", " + Math.min(g0, g1) + ".";
    }

    private static String setsLine(Match m, int lang) {
        StringBuilder sb = new StringBuilder();
        for (int[] h : m.history) {
            if (sb.length() > 0) sb.append(", ");
            if (h[4] == 2) sb.append(h[2]).append(" ").append(h[3]);
            else sb.append(h[0]).append(" ").append(h[1]);
        }
        return sb.toString();
    }

    // ================= Mode pembawa acara (klip rekaman) =================
    /** Hasil: efek suara (boleh null) + daftar klip suara (nama resource raw tanpa awalan v_). */
    public static class Cue {
        public String fx;
        public java.util.List<String> clips = new java.util.ArrayList<>();
        public Cue fx(String f) { fx = f; return this; }
        public Cue add(String c) { clips.add(c); return this; }
    }

    /** Klip untuk skor berjalan. Mengembalikan false jika tidak bisa (angka tie-break > 20). */
    public static boolean scoreClips(Match m, Cue c) { return scoreClips(m, c, new boolean[]{true, true}); }

    public static boolean scoreClips(Match m, Cue c, boolean[] named) {
        if (m.isOver()) return true;
        int s = m.currentServer(), r = 1 - s;
        int a = m.points[s], b = m.points[r];
        if (m.tieBreak || m.superTb) {
            if (a > 20 || b > 20) return false;
            if (a == 0 && b == 0) return true;
            c.add("n_" + a);
            c.add(a == b ? "sama" : "n_" + b);
            return true;
        }
        if (a == 0 && b == 0) return true;
        if (a >= 3 && b >= 3) {
            if (a == b) {
                int d = m.deuceNumber();
                if (m.goldenPoint) c.add("golden");
                else if (m.starPoint && d >= 3) c.add("star50");
                else if (m.starPoint && d == 2) c.add("deuce2");
                else c.add("deuce40");
            }
            else {
                int lead = m.points[0] > m.points[1] ? 0 : 1;
                if (named[lead]) c.add("advantage").add("#N" + lead);
                else c.add(a > b ? "adv_srv" : "adv_rcv");
            }
            return true;
        }
        c.add("p_" + a + "_" + b);
        return true;
    }

    public static Cue cueAfterPoint(Match before, Match after, int scorer) {
        return cueAfterPoint(before, after, scorer, new boolean[]{true, true});
    }

    public static Cue cueAfterPoint(Match before, Match after, int scorer, boolean[] named) {
        Cue c = new Cue();
        if (after.isOver()) {
            if (named[scorer]) return c.fx("fanfare").add("gsm").add("#N" + scorer).add("juara");
            return c.fx("fanfare").add("gsm_juara");
        }
        if (after.history.size() > before.history.size()) {
            c.fx("fanfare");
            if (named[scorer]) c.add("set_untuk").add("#N" + scorer); else c.add("set_plain");
            if (after.superTb) c.add("supertb");
            return c;
        }
        if (after.games[0] + after.games[1] > before.games[0] + before.games[1]) {
            c.fx("cheer");
            if (named[scorer]) c.add("game_untuk").add("#N" + scorer); else c.add("game_plain");
            int g0 = after.games[0], g1 = after.games[1];
            if (g0 == g1) { if (g0 >= 1 && g0 <= 6) c.add("gt_" + g0); }
            else {
                int lead = g0 > g1 ? 0 : 1;
                int hi = Math.max(g0, g1), lo = Math.min(g0, g1);
                if (hi <= 6) {
                    boolean leadSaid = lead == scorer && named[scorer];
                    if (leadSaid) c.add("unggul_" + hi + "_" + lo);
                    else if (named[lead]) c.add("#N" + lead).add("unggul_" + hi + "_" + lo);
                    else c.add("n_" + hi).add("n_" + lo);
                }
            }
            if (after.tieBreak) c.add("tiebreak");
            return c;
        }
        c.fx("ding");
        if (!scoreClips(after, c, named)) c.clips.clear();
        return c;
    }
}
