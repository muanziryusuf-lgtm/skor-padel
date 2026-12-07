import com.skorpadel.app.*;
public class AnnTest2 { public static void main(String[] x) { String[] n={"A","B"};
 for (int lang=0;lang<2;lang++){ Match m=new Match(); m.superTieBreak=true;
 for(int i=0;i<24;i++)m.addPoint(0); Match b=m.copy();
 for(int i=0;i<24;i++){b=m.copy();m.addPoint(1);} System.out.println(Announcer.afterPoint(b,m,1,n,lang));
 b=m.copy();m.addPoint(0);System.out.println(Announcer.afterPoint(b,m,0,n,lang));
 for(int i=0;i<9;i++){b=m.copy();m.addPoint(0);} System.out.println(Announcer.afterPoint(b,m,0,n,lang));
 b=m.copy();m.addPoint(0);System.out.println(Announcer.afterPoint(b,m,0,n,lang));}}}
