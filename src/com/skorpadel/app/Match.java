package com.skorpadel.app;

import java.util.ArrayList;
import java.util.List;

/** Logika skor padel murni (tanpa ketergantungan Android). */
public class Match {
    // Pengaturan
    public boolean goldenPoint = false;
    /** Star point: 40-40 deuce, 45-45 deuce lagi, 50-50 golden point (poin berikutnya menang). */
    public boolean starPoint = true;
    public int bestOf = 3;            // 1, 3, atau 5
    public boolean superTieBreak = false; // set penentu dimainkan sebagai super tie-break (10 poin)

    // State
    public int[] points = {0, 0};
    public int[] games = {0, 0};
    public int[] sets = {0, 0};
    public boolean tieBreak = false;
    public boolean superTb = false;
    public int tbStarter = 0;
    public int server = 0;            // tim yang servis pada game biasa
    public int winner = -1;
    /** Riwayat set selesai: {gamesA, gamesB, tbA, tbB, jenis} jenis: 0=biasa,1=tiebreak,2=super tb */
    public List<int[]> history = new ArrayList<>();

    public Match copy() {
        Match m = new Match();
        m.goldenPoint = goldenPoint; m.starPoint = starPoint; m.bestOf = bestOf; m.superTieBreak = superTieBreak;
        m.points = points.clone(); m.games = games.clone(); m.sets = sets.clone();
        m.tieBreak = tieBreak; m.superTb = superTb; m.tbStarter = tbStarter;
        m.server = server; m.winner = winner;
        for (int[] h : history) m.history.add(h.clone());
        return m;
    }

    public boolean isOver() { return winner >= 0; }

    /** Tentukan tim yang servis sekarang (juga berlaku di tengah tie-break). */
    public void setServer(int t) {
        if (tieBreak || superTb) {
            if (currentServer() != t) tbStarter = 1 - tbStarter;
        } else {
            server = t;
        }
    }

    public int setsToWin() { return bestOf / 2 + 1; }

    public int currentSetNumber() { return history.size() + 1; }

    /** Server saat ini (memperhitungkan rotasi tie-break). */
    public int currentServer() {
        if (!(tieBreak || superTb)) return server;
        int n = points[0] + points[1];
        int block = (n + 1) / 2; // poin 1 oleh starter, lalu bergantian tiap 2 poin
        return (block % 2 == 0) ? tbStarter : 1 - tbStarter;
    }

    public void addPoint(int w) {
        if (isOver()) return;
        int l = 1 - w;
        points[w]++;
        if (tieBreak || superTb) {
            int target = superTb ? 10 : 7;
            if (points[w] >= target && points[w] - points[l] >= 2) {
                if (superTb) {
                    history.add(new int[]{w == 0 ? 1 : 0, w == 0 ? 0 : 1, points[0], points[1], 2});
                } else {
                    games[w]++;
                    history.add(new int[]{games[0], games[1], points[0], points[1], 1});
                }
                server = 1 - tbStarter;
                winSet(w);
            }
            return;
        }
        boolean decider = starPoint && !goldenPoint && points[l] >= 5 && points[w] == points[l] + 1; // poin setelah 50-50
        if (points[w] >= 4 && (goldenPoint || decider || points[w] - points[l] >= 2)) {
            winGame(w);
        }
    }

    private void winGame(int w) {
        int l = 1 - w;
        games[w]++;
        points[0] = points[1] = 0;
        server = 1 - server;
        if (games[w] >= 6 && games[w] - games[l] >= 2) {
            history.add(new int[]{games[0], games[1], 0, 0, 0});
            winSet(w);
        } else if (games[0] == 6 && games[1] == 6) {
            tieBreak = true;
            tbStarter = server;
        }
    }

    private void winSet(int w) {
        sets[w]++;
        points[0] = points[1] = 0;
        games[0] = games[1] = 0;
        tieBreak = false;
        superTb = false;
        if (sets[w] >= setsToWin()) {
            winner = w;
            return;
        }
        int need = setsToWin() - 1;
        if (superTieBreak && bestOf > 1 && sets[0] == need && sets[1] == need) {
            superTb = true;
            tbStarter = server;
        }
    }

    private static String pt(int p) {
        switch (p) { case 0: return "0"; case 1: return "15"; case 2: return "30"; default: return "40"; }
    }

    private boolean star() { return starPoint && !goldenPoint; }

    /** Tingkat deuce: 40 (deuce ke-1), 45 (ke-2), 50 (ke-3 / golden point). */
    private String deuceLevel(int p) {
        if (!star()) return "40";
        if (p <= 3) return "40";
        if (p == 4) return "45";
        return "50";
    }

    /** Nomor deuce saat ini (1, 2, 3...) jika skor sama di 40 ke atas, selain itu 0. */
    public int deuceNumber() {
        if (tieBreak || superTb) return 0;
        if (points[0] >= 3 && points[0] == points[1]) return points[0] - 2;
        return 0;
    }

    /** True jika poin berikutnya menentukan game (golden point). */
    public boolean isGoldenPointNow() {
        int d = deuceNumber();
        if (d == 0) return false;
        return goldenPoint || (star() && d >= 3);
    }

    /** Teks poin untuk tim t. */
    public String pointText(int t) {
        if (tieBreak || superTb) return String.valueOf(points[t]);
        int a = points[t], b = points[1 - t];
        if (a >= 3 && b >= 3) {
            if (a == b) return deuceLevel(a);
            return a > b ? "AD" : deuceLevel(a);
        }
        return pt(a);
    }

    /** Label status: DEUCE, GOLDEN POINT, ADVANTAGE, TIE-BREAK, dll. */
    public String statusText() {
        if (isOver()) return "";
        if (superTb) return "SUPER TIE-BREAK";
        if (tieBreak) return "TIE-BREAK";
        if (points[0] >= 3 && points[1] >= 3) {
            if (points[0] == points[1]) {
                if (isGoldenPointNow()) return "GOLDEN POINT";
                int d = deuceNumber();
                return d >= 2 ? "DEUCE KE-" + d : "DEUCE";
            }
            return "ADVANTAGE";
        }
        return "";
    }

    public static String setLabel(int[] h) {
        if (h[4] == 2) return "[" + h[2] + "-" + h[3] + "]";
        if (h[4] == 1) return h[0] + "-" + h[1] + "(" + Math.min(h[2], h[3]) + ")";
        return h[0] + "-" + h[1];
    }

    // ---- serialisasi sederhana ----
    public String serialize() {
        StringBuilder sb = new StringBuilder();
        sb.append(goldenPoint ? 1 : 0).append(',').append(bestOf).append(',').append(superTieBreak ? 1 : 0).append(',')
          .append(points[0]).append(',').append(points[1]).append(',').append(games[0]).append(',').append(games[1]).append(',')
          .append(sets[0]).append(',').append(sets[1]).append(',').append(tieBreak ? 1 : 0).append(',').append(superTb ? 1 : 0).append(',')
          .append(tbStarter).append(',').append(server).append(',').append(winner).append(',').append(starPoint ? 1 : 0);
        for (int[] h : history) {
            sb.append(';');
            for (int i = 0; i < h.length; i++) { if (i > 0) sb.append(','); sb.append(h[i]); }
        }
        return sb.toString();
    }

    public static Match deserialize(String s) {
        try {
            String[] parts = s.split(";");
            String[] f = parts[0].split(",");
            int[] v = new int[f.length];
            for (int i = 0; i < f.length; i++) v[i] = Integer.parseInt(f[i]);
            Match m = new Match();
            m.goldenPoint = v[0] == 1; m.bestOf = v[1]; m.superTieBreak = v[2] == 1;
            m.points = new int[]{v[3], v[4]}; m.games = new int[]{v[5], v[6]}; m.sets = new int[]{v[7], v[8]};
            m.tieBreak = v[9] == 1; m.superTb = v[10] == 1; m.tbStarter = v[11]; m.server = v[12]; m.winner = v[13];
            m.starPoint = v.length > 14 ? v[14] == 1 : true;
            for (int i = 1; i < parts.length; i++) {
                String[] g = parts[i].split(",");
                int[] h = new int[5];
                for (int j = 0; j < 5; j++) h[j] = Integer.parseInt(g[j]);
                m.history.add(h);
            }
            return m;
        } catch (Exception e) {
            return null;
        }
    }
}
