import com.skorpadel.app.Match;
public class MatchTest {
    static int fails = 0;
    static void eq(Object a, Object b, String msg) { if (!String.valueOf(a).equals(String.valueOf(b))) { fails++; System.out.println("FAIL " + msg + ": " + a + " != " + b); } }
    static void pts(Match m, int t, int n) { for (int i = 0; i < n; i++) m.addPoint(t); }
    public static void main(String[] a) {
        Match m = new Match();
        m.addPoint(0); eq(m.pointText(0), "15", "15");
        m.addPoint(0); eq(m.pointText(0), "30", "30");
        m.addPoint(0); eq(m.pointText(0), "40", "40");
        pts(m, 1, 3); eq(m.statusText(), "DEUCE", "deuce");
        m.addPoint(0); eq(m.pointText(0), "AD", "ad"); eq(m.pointText(1), "40", "ad other");
        m.addPoint(1); eq(m.statusText(), "DEUCE KE-2", "back to deuce");
        m.addPoint(1); m.addPoint(1); eq(m.games[1], 1, "game B"); eq(m.server, 1, "server rotates");
        // golden point
        Match g = new Match(); g.goldenPoint = true;
        pts(g, 0, 3); pts(g, 1, 3); eq(g.statusText(), "GOLDEN POINT", "gp"); g.addPoint(1); eq(g.games[1], 1, "gp win");
        // set 6-4
        Match s = new Match();
        for (int i = 0; i < 4; i++) { pts(s, 0, 4); pts(s, 1, 4); }
        pts(s, 0, 8); eq(s.sets[0], 1, "set 6-4"); eq(Match.setLabel(s.history.get(0)), "6-4", "label");
        // tiebreak
        Match t = new Match();
        for (int i = 0; i < 5; i++) { pts(t, 0, 4); pts(t, 1, 4); }
        pts(t, 0, 4); pts(t, 1, 4);
        eq(t.tieBreak, true, "tb at 6-6"); int st = t.currentServer();
        t.addPoint(0); eq(t.currentServer(), 1 - st, "tb serve switch after 1");
        t.addPoint(0); eq(t.currentServer(), 1 - st, "tb same after 2");
        t.addPoint(0); eq(t.currentServer(), st, "tb back after 3");
        pts(t, 1, 5); pts(t, 0, 3); // 6-5 -> ?
        eq(t.points[0] + "-" + t.points[1], "6-5", "tb pts");
        t.addPoint(0); eq(t.sets[0], 1, "tb set won"); eq(Match.setLabel(t.history.get(0)), "7-6(5)", "tb label");
        eq(t.server, 1 - st, "after tb server");
        // match best of 3 with super tb
        Match x = new Match(); x.superTieBreak = true;
        pts(x, 0, 24); eq(x.sets[0], 1, "set1"); pts(x, 1, 24); eq(x.sets[1], 1, "set2");
        eq(x.superTb, true, "super tb"); eq(x.statusText(), "SUPER TIE-BREAK", "stb text");
        pts(x, 0, 9); pts(x, 1, 9); x.addPoint(0); eq(x.isOver(), false, "10-9 not over"); x.addPoint(0);
        eq(x.winner, 0, "winner"); eq(Match.setLabel(x.history.get(2)), "[11-9]", "stb label");
        x.addPoint(1); eq(x.history.size(), 3, "no points after win");
        // best of 1
        Match o = new Match(); o.bestOf = 1; pts(o, 1, 24); eq(o.winner, 1, "bo1");
        // serialize
        Match r = Match.deserialize(x.serialize()); eq(r.serialize(), x.serialize(), "serialize");
        Match c = t.copy(); c.addPoint(1); eq(t.points[1] != c.points[1] || t.games[1] != c.games[1], true, "copy independent");
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAIL");
    }
}
