package cool.ibukifuuko.nagisafetch;
import java.util.*;
public class IdentityStyleTest {
 public static void main(String[] args){
  assert IdentityStyle.name(" ").equals("古河渚");assert IdentityStyle.name(" abc ").equals("abc");
  assert IdentityStyle.portrait(true,null,"x","c")==null;
  assert IdentityStyle.portrait(true,"a","b","c").equals("a");
  assert IdentityStyle.portrait(false,"a","b","c").equals("b");
  assert IdentityStyle.portrait(false,"a",null,"c").equals("c");
  Composition f=Composition.CENTER.gesture(200,100,100,100,20,20,40,40,2);
  assert IdentityStyle.focus(true,f,Composition.CENTER)==f;
  assert IdentityStyle.focus(false,f,Composition.CENTER)==Composition.CENTER;
  Map<String,String> refs=new HashMap<>();Set<String> keys=new HashSet<>();
  for(ThemeBook t:ThemeBook.ALL)for(String field:new String[]{"mark.uri","portrait","wall"}){assert keys.add(t.key(field));}
  keys.add("portrait");keys.add(IdentityStyle.URI);
  refs.put("atelier.test.mark.text","u");for(String k:keys){refs.put(k,"u");assert IdentityStyle.referenced(refs,"u");refs.remove(k);}
  assert !IdentityStyle.referenced(refs,"u");
  for(int i=0;i<4;i++)for(int j=0;j<3;j++){
   IdentityStyle m=new IdentityStyle(i,j," ");assert m.title().equals("NagisaFetch")&&m.align==j;
   assert m.caption(false)==(i!=3);assert m.caption(true)==(i==0||i==2);assert m.image()==(i==1||i==2);
  }
  assert new IdentityStyle(9,-1,null).mode==0;
  System.out.println("IDENTITY_OK refs="+keys.size()+" modes=12");
 }
}
