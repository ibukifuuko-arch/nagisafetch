package cool.ibukifuuko.nagisafetch;
import java.util.*;
final class Portraits {
    static final String LIB="portrait.library.v1";
    static final String SCARF="builtin://portrait/scarf", TIDE="builtin://portrait/tide";
    static final String[] CAST={"nagisa","ushio","fuuko"};
    static final String[] NAMES={"古河渚","冈崎汐","伊吹风子"};
    static final String SLOT="clannad.art.";
    static String key(int i){return SLOT+CAST[i];}
    static String asset(int i){return "clannad/"+CAST[i]+".png";}
    static String id(int i){return "builtin://clannad/"+CAST[i];}
    static int index(String uri){for(int i=0;i<CAST.length;i++)if(id(i).equals(uri))return i;return -1;}
    static boolean builtin(String s){return SCARF.equals(s)||TIDE.equals(s)||index(s)>=0;}
    static boolean local(String s){return s!=null&&s.startsWith("content://")&&s.length()>10;}
    static boolean writable(boolean locked,boolean common,boolean hasOverride){return !locked&&(!common||!hasOverride);}
    static Set<String> library(Map<String,?> all){
        TreeSet<String> result=new TreeSet<>();Object stored=all.get(LIB);
        if(stored instanceof Set){for(Object x:(Set<?>)stored)if(x instanceof String&&local((String)x))result.add((String)x);}
        else for(Map.Entry<String,?> e:all.entrySet()){
            String k=e.getKey();Object v=e.getValue();
            if((k.equals("portrait")||k.equals(IdentityStyle.URI)||k.startsWith("atelier.")&&k.endsWith(".portrait"))&&v instanceof String&&local((String)v))result.add((String)v);
        }
        return result;
    }
}
