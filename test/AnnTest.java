import com.skorpadel.app.*;
public class AnnTest {
    public static void main(String[] x) {
        String[] n = {"Rudi Budi", "Andi Joko"};
        Match m = new Match();
        int[] seq = {0,1,0,0,1,1,0,1,1,1};
        for (int lang = 0; lang < 2; lang++) {
            m = new Match(); m.superTieBreak = true;
            for (int w : seq) { Match b = m.copy(); m.addPoint(w); System.out.println(Announcer.afterPoint(b, m, w, n, lang)); }
            for (int i = 0; i < 23; i++) { Match b = m.copy(); m.addPoint(0); if (i % 4 == 3 || i > 20) System.out.println(Announcer.afterPoint(b, m, 0, n, lang)); }
            for (int i = 0; i < 25; i++) { Match b = m.copy(); m.addPoint(1); if (i > 21) System.out.println(Announcer.afterPoint(b, m, 1, n, lang)); }
            for (int i = 0; i < 10; i++) { Match b = m.copy(); m.addPoint(1); if (i > 7) System.out.println(Announcer.afterPoint(b, m, 1, n, lang)); }
            System.out.println("----");
        }
    }
}
