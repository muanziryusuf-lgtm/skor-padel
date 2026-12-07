import com.skorpadel.app.*;
public class StarTest { static int f=0; static void eq(Object a,Object b,String m){ if(!String.valueOf(a).equals(String.valueOf(b))){f++;System.out.println("FAIL "+m+": "+a+" != "+b);} }
 public static void main(String[] x){
  Match m=new Match(); // starPoint default
  for(int i=0;i<3;i++){m.addPoint(0);m.addPoint(1);}
  eq(m.pointText(0)+"-"+m.pointText(1),"40-40","d1"); eq(m.statusText(),"DEUCE","d1s");
  m.addPoint(0); eq(m.pointText(0)+"-"+m.pointText(1),"AD-40","adv1");
  m.addPoint(1); eq(m.pointText(0)+"-"+m.pointText(1),"45-45","d2"); eq(m.statusText(),"DEUCE KE-2","d2s");
  m.addPoint(1); eq(m.pointText(0)+"-"+m.pointText(1),"45-AD","adv2"); eq(m.games[1],0,"no game yet");
  m.addPoint(0); eq(m.pointText(0)+"-"+m.pointText(1),"50-50","d3"); eq(m.statusText(),"GOLDEN POINT","gp");
  Match b=m.copy(); m.addPoint(0); eq(m.games[0],1,"golden wins game"); eq(Announcer.cueAfterPoint(b,m,0).clips,"[game_untuk, #N0, unggul_1_0]","cue");
  // announcer clips
  Match c=new Match(); for(int i=0;i<4;i++){c.addPoint(0);c.addPoint(1);} Announcer.Cue q=new Announcer.Cue(); Announcer.scoreClips(c,q); eq(q.clips,"[deuce2]","clip d2");
  c.addPoint(0); c.addPoint(1); q=new Announcer.Cue(); Announcer.scoreClips(c,q); eq(q.clips,"[star50]","clip 50");
  eq(Announcer.score(c,new String[]{"A","B"},0),"Golden point. Poin penentu","tts 50");
  // advantage mode unlimited
  Match d=new Match(); d.starPoint=false; for(int i=0;i<8;i++){d.addPoint(0);d.addPoint(1);} eq(d.pointText(0),"40","adv mode 40"); d.addPoint(0); eq(d.games[0],0,"adv mode no win"); 
  // golden mode
  Match g=new Match(); g.goldenPoint=true; for(int i=0;i<3;i++){g.addPoint(0);g.addPoint(1);} eq(g.statusText(),"GOLDEN POINT","golden mode"); g.addPoint(1); eq(g.games[1],1,"golden mode win");
  // serialize
  Match r=Match.deserialize(d.serialize()); eq(r.starPoint,false,"ser star false");
  Match old=Match.deserialize("0,3,0,0,0,0,0,0,0,0,0,0,0,-1"); eq(old.starPoint,true,"old format");
  System.out.println(f==0?"ALL PASS":f+" FAIL"); }}
class ServeTest { public static void main(String[] a){ Match m=new Match(); m.setServer(1); System.out.println(m.currentServer()==1?"srv ok":"srv FAIL");
 for(int i=0;i<12;i++){ for(int k=0;k<4;k++) m.addPoint(i%2);} System.out.println("tb "+m.tieBreak); m.addPoint(0); int s=m.currentServer(); m.setServer(1-s); System.out.println(m.currentServer()==1-s?"tb srv ok":"tb srv FAIL");
 Match g=new Match(); for(int i=0;i<5;i++) g.addPoint(1); for(int i=0;i<4;i++) g.addPoint(0);
 Match b=g.copy(); g.addPoint(0); System.out.println(Announcer.cueAfterPoint(b,g,0).clips);
 b=g.copy(); g.addPoint(0); System.out.println(Announcer.cueAfterPoint(b,g,0).clips); }}
