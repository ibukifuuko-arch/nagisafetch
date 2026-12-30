package cool.ibukifuuko.nagisafetch;

import java.util.*;

/** Indices are ephemeral UI handles. Only the generated ID is used for storage. */
final class ThemeShelf {
    static final int LIMIT=24;
    private final ArrayList<ThemeBook> entries=new ArrayList<>(Arrays.asList(ThemeBook.ALL));
    ThemeShelf(Map<String,?> prefs){
        for(String key:new TreeSet<>(prefs.keySet())){
            if(full())break;
            if(!key.matches("atelier\\.local_[0-9a-f]{32}\\.palette"))continue;
            String id=key.substring(8,key.lastIndexOf('.'));
            Object name=prefs.get("atelier."+id+".name"),palette=prefs.get(key);
            if(!(name instanceof String)||!valid((String)name)||!(palette instanceof String))continue;
            ThemeBook base=ThemeFile.palette((String)palette);
            if(base!=null)entries.add(new ThemeBook(id,(String)name,base));
        }
    }
    static boolean valid(String name){
        return name!=null&&name.length()<=24&&name.equals(name.trim())&&name.matches("[\\p{L}\\p{Nd}][\\p{L}\\p{Nd} _·-]*");
    }
    boolean taken(String name){for(ThemeBook t:entries)if(t.title.equalsIgnoreCase(name))return true;return false;}
    boolean full(){return size()>=ThemeBook.ALL.length+LIMIT;}
    int size(){return entries.size();}
    ThemeBook get(int i){return entries.get(i);}
    int resolve(String id,int legacy){
        for(int i=ThemeBook.ALL.length;i<size();i++)if(get(i).id.equals(id))return i;
        return ThemeBook.resolve(id,legacy);
    }
    ThemeBook create(String name,ThemeBook source){
        if(full()||!valid(name)||taken(name))throw new IllegalArgumentException();
        return new ThemeBook("local_"+UUID.randomUUID().toString().replace("-",""),name,ThemeFile.palette(source.palette()));
    }
    void add(ThemeBook t){entries.add(t);}
    void remove(int index){if(index>=ThemeBook.ALL.length)entries.remove(index);}
}
