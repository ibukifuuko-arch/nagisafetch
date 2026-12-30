package cool.ibukifuuko.nagisafetch;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** v1: flat JSON with literal ASCII identifiers only. No user text, nested data or external IDs. */
final class ThemeFile {
    static final int LIMIT=4096;
    final ThemeBook base;
    final PaneStyle pane;
    final int strength;
    private ThemeFile(ThemeBook base,PaneStyle pane,int strength){
        this.base=base;this.pane=pane;this.strength=strength;
    }
    static ThemeBook palette(String id){
        for(ThemeBook t:ThemeBook.ALL)if(t.id.equals(id))return t;
        return null;
    }
    static byte[] encode(ThemeBook style,PaneStyle p,int strength){
        ThemeBook base=palette(style.palette());
        String json="{\"version\":1,\"palette\":\""+base.id+"\",\"opacity\":"+p.opacity+
            ",\"blur\":"+p.blur+",\"radius\":"+p.radius+",\"gap\":"+p.gap+",\"clock\":"+p.clock+
            ",\"glass\":"+p.glass+",\"contrast\":"+p.contrast+",\"strength\":"+strength+"}\n";
        return json.getBytes(StandardCharsets.UTF_8);
    }
    // A deliberately small subset: no escapes, numeric coercion, comments or alternate spellings.
    private static final String WS="[ \\r\\n\\t]*+";
    private static final Pattern FIELD=Pattern.compile(WS+"\"([a-z]{1,12})\""+WS+":"+WS+
        "(\"[a-z]{1,16}\"|0|[1-9][0-9]{0,2}|true|false)"+WS+"([,}])");
    private static int number(Map<String,String> fields,String key,int min,int max)throws IOException{
        String value=fields.remove(key);
        if(value==null||!value.matches("[0-9]+"))throw new IOException();
        int n=Integer.parseInt(value);
        if(n<min||n>max)throw new IOException();
        return n;
    }
    private static boolean flag(Map<String,String> fields,String key)throws IOException{
        String value=fields.remove(key);
        if("true".equals(value))return true;
        if("false".equals(value))return false;
        throw new IOException();
    }
    static ThemeFile read(InputStream in)throws IOException{
        if(in==null)throw new IOException();
        byte[] bytes=new byte[LIMIT+1];int n=0;
        while(n<bytes.length){
            int got=in.read(bytes,n,bytes.length-n);
            if(got<0)break;
            if(got==0)throw new IOException();
            n+=got;
        }
        if(n>LIMIT)throw new IOException();
        String json=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes,0,n)).toString();
        Matcher start=Pattern.compile(WS+"\\{").matcher(json);
        if(!start.lookingAt())throw new IOException();
        Matcher field=FIELD.matcher(json);int pos=start.end();
        Map<String,String> values=new HashMap<>();
        do{
            if(!field.region(pos,json.length()).lookingAt()||values.put(field.group(1),field.group(2))!=null)throw new IOException();
            pos=field.end();
        }while(field.group(3).equals(","));
        if(!json.substring(pos).matches(WS))throw new IOException();
        number(values,"version",1,1);
        String id=values.remove("palette");
        if(id==null||!id.startsWith("\""))throw new IOException();
        ThemeBook base=palette(id.substring(1,id.length()-1));
        if(base==null)throw new IOException();
        PaneStyle p=new PaneStyle();
        p.opacity=number(values,"opacity",20,100);p.blur=number(values,"blur",0,24);
        p.radius=number(values,"radius",0,36);p.gap=number(values,"gap",0,28);
        p.clock=number(values,"clock",0,3);p.glass=flag(values,"glass");p.contrast=flag(values,"contrast");
        int amount=number(values,"strength",0,100);
        if(!values.isEmpty())throw new IOException();
        return new ThemeFile(base,p,amount);
    }
}
