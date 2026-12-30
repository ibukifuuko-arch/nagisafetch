package cool.ibukifuuko.nagisafetch;

final class IdentityStyle {
    static final String NAME="mascot.name", LOCK="mascot.lock", URI="mascot.uri", FRAME="mascot.frame";
    static final int TEXT=0,IMAGE=1,BOTH=2,HIDDEN=3;
    static String name(String s){return clean(s,"古河渚");}
    static String clean(String s,String fallback){return s==null||s.trim().isEmpty()?fallback:s.trim();}
    static <T> T portrait(boolean locked,T snapshot,T local,T common){return locked?snapshot:local!=null?local:common;}
    static Composition focus(boolean locked,Composition snapshot,Composition local){return locked?snapshot:local;}
    static boolean referenced(java.util.Map<String,?> all,String uri){
        Object library=all.get(Portraits.LIB);
        if(library instanceof java.util.Set&&((java.util.Set<?>)library).contains(uri))return true;
        for(java.util.Map.Entry<String,?> e:all.entrySet()){
            String k=e.getKey();
            if((URI.equals(k)||k.startsWith(Portraits.SLOT)||"portrait".equals(k)||k.startsWith("atelier.")&&(k.endsWith(".portrait")||k.endsWith(".wall")||k.endsWith(".mark.uri")))&&uri.equals(e.getValue()))return true;
        }
        return false;
    }
    int mode,align;
    String text="";
    String title(){return clean(text,"NagisaFetch");}
    boolean image(){return mode==IMAGE||mode==BOTH;}
    boolean caption(boolean loaded){return mode!=HIDDEN&&(mode!=IMAGE||!loaded);}
    IdentityStyle(){}
    IdentityStyle(int m,int a,String t){mode=m>=0&&m<=3?m:0;align=a>=0&&a<=2?a:0;text=t==null?"":t;}
}
