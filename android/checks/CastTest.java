package cool.ibukifuuko.nagisafetch;
import java.util.*;
public final class CastTest {
    public static void main(String[] args){
        Set<String> keys=new HashSet<>();Map<String,Object> store=new HashMap<>();
        assert Portraits.CAST.length==3 && Portraits.NAMES.length==3;
        for(int i=0;i<3;i++){
            assert keys.add(Portraits.key(i));
            assert Portraits.index(Portraits.id(i))==i && Portraits.builtin(Portraits.id(i));
            assert !Portraits.local(Portraits.id(i));
            assert Portraits.asset(i).equals("clannad/"+Portraits.CAST[i]+".png");
            String u="content://documents/"+i;store.put(Portraits.key(i),u);
            assert IdentityStyle.referenced(store,u);store.put("portrait",u);store.remove(Portraits.key(i));
            assert IdentityStyle.referenced(store,u);store.clear();assert !IdentityStyle.referenced(store,u);
        }
        assert !Portraits.builtin("builtin://clannad/../other");assert !Portraits.builtin(null);
        assert Portraits.builtin(Portraits.TIDE)&&Portraits.builtin(Portraits.SCARF);
        System.out.println("CAST_OK 3 slots, URI retention and legacy IDs");
    }
}
