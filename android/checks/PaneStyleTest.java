package cool.ibukifuuko.nagisafetch;
import java.util.*;
public final class PaneStyleTest {
    static int checks;
    static void check(boolean test){if(!test)throw new AssertionError("case "+checks);checks++;}
    public static void main(String[] args){
        PaneStyle p=PaneStyle.decode(null);check(p.opacity==55 && p.gap==12 && p.blur==8 && p.radius==24 && p.clock==PaneStyle.INFO && p.glass && p.contrast);
        check(p.encode().equals(PaneStyle.decode("bad,settings").encode()));check(p.encode().equals(PaneStyle.decode("1,2,3,4,x,6,7").encode()));
        PaneStyle q=PaneStyle.decode("-5,102,79,-1,18,0,0");check(q.encode().equals("20,24,36,0,0,0,0"));
        check(q.blurFor(90,50)==0 && p.blurFor(0,50)==0 && p.blurFor(80,100)==0 && p.blurFor(80,55)==8);
        Set<String> keys=new HashSet<>();double min=100;
        for(ThemeBook t:ThemeBook.ALL){check(keys.add(t.key("pane.v1")));for(boolean dark:new boolean[]{true,false}){
            check(p.alpha(t,dark,0)==100);check(q.alpha(t,dark,100)==20);
            for(int v:new int[]{1,25,40,75,80,100})for(int a:new int[]{20,35,55,75,92,100}){
                PaneStyle sample=PaneStyle.decode(a+",8,24,12,2,1,1");int alpha=sample.alpha(t,dark,v);check(alpha>=a&&alpha<=100);int base=PaneStyle.worst(t,dark,v,alpha);
                for(int color:new int[]{t.ink(dark),t.color(dark,0),t.color(dark,1),t.color(dark,2),t.color(dark,3)}){
                    int result=sample.text(color,dark,base);double ratio=PaneStyle.ratio(result,base);min=Math.min(min,ratio);check(ratio>=4.5);
                }
            }
        }}
        for(int i=0;i<4;i++){p.clock=i;PaneStyle clone=PaneStyle.decode(p.encode());check(clone.clock==i);clone.opacity=20;check(p.opacity==55);}
        for(int radius:new int[]{0,1,8,24,40}){
            int[] pixels=new int[15],work=new int[15];Arrays.fill(pixels,0xff124386);PaneStyle.pass(pixels,work,3,5,radius);PaneStyle.pass(work,pixels,5,3,radius);for(int x:pixels)check(x==0xff124386);
        }
        int[] dots={0xff000000,0xffffffff,0xff000000},dest=new int[3];PaneStyle.pass(dots,dest,3,1,1);for(int x:dest)check(x==0xff555555);
        System.out.println("PANE_CHECKS_OK "+checks+" themes="+keys.size()+" minContrast="+min);
    }
}
