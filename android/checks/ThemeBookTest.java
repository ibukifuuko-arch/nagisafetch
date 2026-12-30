package cool.ibukifuuko.nagisafetch;
import java.util.*;
public final class ThemeBookTest {
    static int count;
    static void check(boolean ok){if(!ok)throw new AssertionError("case "+count);count++;}
    static double luminance(int color){double l=0;double[] weights={.0722,.7152,.2126};for(int i=0;i<3;i++){double c=(color>>(8*i)&255)/255.;l+=weights[i]*(c<=.04045?c/12.92:Math.pow((c+.055)/1.055,2.4));}return l;}
    static double ratio(int a,int b){double x=luminance(a)+.05,y=luminance(b)+.05;return Math.max(x,y)/Math.min(x,y);}
    public static void main(String[] args){
        check(ThemeBook.ALL.length==11);Set<String> keys=new HashSet<>();String[] legacy={"nagisa","nord","iris","matcha"};
        for(int i=0;i<4;i++)check(ThemeBook.ALL[ThemeBook.resolve(null,i)].id.equals(legacy[i]));
        check(ThemeBook.resolve("missing",999)==0);check(ThemeBook.resolve(null,-1)==0);
        check(ThemeBook.clamp(-80)==0 && ThemeBook.clamp(50)==50 && ThemeBook.clamp(90)==75);
        double min=30;
        for(int i=0;i<11;i++){
            ThemeBook t=ThemeBook.ALL[i];check(ThemeBook.resolve(t.id,1)==i);
            for(String f:new String[]{"portrait","wall","strength","star"})check(keys.add(t.key(f)));
            for(boolean dark:new boolean[]{false,true}){
                Set<Integer> palette=new HashSet<>();
                for(int g=0;g<4;g++){
                    palette.add(t.color(dark,g));
                    for(int background:new int[]{t.surface(dark),t.page(dark)}){
                        double v=ratio(t.color(dark,g),background);min=Math.min(min,v);
                        if(v<4.5)throw new AssertionError(t.id+" contrast "+v);check(v>=4.5);check(ratio(t.ink(dark),background)>=4.5);
                    }
                }
                if(t.id.equals("dango")||t.id.equals("sora"))check(palette.size()==4);
            }
        }
        System.out.println("THEMES_OK checks="+count+" ids=11 asset_keys="+keys.size()+" minAccentContrast="+min);
    }
}
