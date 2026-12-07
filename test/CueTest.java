import com.skorpadel.app.*;
import java.io.File;
import java.util.*;
public class CueTest { public static void main(String[] x) {
  Random r = new Random(1); Set<String> used = new TreeSet<>(); int bad = 0, sims = 0;
  for (int sim = 0; sim < 3000; sim++) {
    Match m = new Match(); m.goldenPoint = sim % 2 == 0; m.superTieBreak = sim % 3 == 0; m.bestOf = new int[]{1,3,5}[sim % 3];
    while (!m.isOver()) { int w = r.nextDouble() < 0.5 ? 0 : 1; Match b = m.copy(); m.addPoint(w);
      Announcer.Cue c = Announcer.cueAfterPoint(b, m, w);
      if (c.clips.isEmpty()) bad++;
      for (String n : c.clips) { used.add(n); if (!n.startsWith("#N") && !new File("res/raw/v_" + n + ".ogg").exists()) { System.out.println("MISSING " + n); return; } }
      if (c.fx != null && !new File("res/raw/fx_" + c.fx + ".ogg").exists()) { System.out.println("MISSING fx " + c.fx); return; }
    } sims++; }
  System.out.println("sims " + sims + " used clips " + used.size() + " empty cues " + bad);
  File[] all = new File("res/raw").listFiles(); int unused = 0;
  for (File f : all) { String n = f.getName(); if (n.startsWith("v_") && !used.contains(n.substring(2, n.length()-4))) { unused++; System.out.print(n + " "); } }
  System.out.println("\nunused " + unused);
}}
