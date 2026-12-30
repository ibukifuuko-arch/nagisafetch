package cool.ibukifuuko.nagisafetch;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class ThemeSharingTest {
    static int tests;
    static void check(boolean ok){if(!ok)throw new AssertionError("case "+tests);tests++;}
    static ThemeFile read(String s)throws IOException{return ThemeFile.read(new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)));}
    static void reject(String bad){try{read(bad);throw new AssertionError(bad);}catch(IOException expected){tests++;}}
    public static void main(String[] args)throws Exception{
        Map<String,Object> prefs=new HashMap<>();
        ThemeShelf shelf=new ThemeShelf(prefs);
        for(String bad:new String[]{null,""," "," ../","/sdcard","content://test","x\n","x\u202e","<script>","1234567890123456789012345"})check(!ThemeShelf.valid(bad));
        for(ThemeBook t:ThemeBook.ALL){
            ThemeBook local=shelf.create("搭配 "+t.title,t);shelf.add(local);
            prefs.put(local.key("palette"),local.palette());prefs.put(local.key("name"),local.title);
            check(!local.key("portrait").equals(t.key("portrait"))&&shelf.taken(local.title));
            for(boolean dark:new boolean[]{true,false})for(int i=0;i<4;i++)check(t.bar(dark,i)==local.bar(dark,i)&&t.color(dark,i)==local.color(dark,i));
            PaneStyle p=PaneStyle.decode("20,24,36,28,3,0,1");
            byte[] bytes=ThemeFile.encode(local,p,100);
            check(Arrays.equals(bytes,ThemeFile.encode(t,p,100)));
            ThemeFile restored=ThemeFile.read(new ByteArrayInputStream(bytes));
            check(restored.pane.encode().equals(p.encode())&&restored.base==t&&restored.strength==100);
        }
        ThemeBook copy=shelf.create("本地副本",shelf.get(11));check(copy.palette().equals("nagisa"));
        prefs.put("atelier.fake.palette","nagisa");prefs.put("atelier.fake.name","别名");
        ThemeShelf restart=new ThemeShelf(prefs);check(restart.size()==22&&restart.resolve(null,3)==3);
        for(int i=11;i<shelf.size();i++){
            ThemeBook t=shelf.get(i);ThemeBook found=restart.get(restart.resolve(t.id,0));check(found.id.equals(t.id)&&found.title.equals(t.title));
        }
        String uri="content://test/art";prefs.put(copy.key("portrait"),uri);prefs.put(shelf.get(11).key("wall"),uri);
        prefs.remove(copy.key("portrait"));check(IdentityStyle.referenced(prefs,uri));
        prefs.remove(shelf.get(11).key("wall"));check(!IdentityStyle.referenced(prefs,uri));
        String json=new String(ThemeFile.encode(copy,new PaneStyle(),80),StandardCharsets.UTF_8);
        check(json.equals("{\"version\":1,\"palette\":\"nagisa\",\"opacity\":55,\"blur\":8,\"radius\":24,\"gap\":12,\"clock\":0,\"glass\":true,\"contrast\":true,\"strength\":80}\n"));
        for(String key:new String[]{"name","uri","portrait","root","nickname","script","path","version","title","id"})reject(json.replace("{","{\""+key+"\":1,"));
        for(String bad:new String[]{"1.0","2","01","1e0","\"1\"","-1","null","[]","{}"})reject(json.replace(":1,",":"+bad+","));
        for(String bad:new String[]{"TRUE","True","\"true\"","1","null"})reject(json.replace("true",bad));
        for(String bad:new String[]{"unknown","local_123","../test","中","nagisa\\n"})reject(json.replace("nagisa",bad));
        for(String[] pair:new String[][]{{":55",":19"},{":8,",":25,"},{":24,",":37,"},{":12,",":29,"},{":0,",":4,"},{":80",":101"}})reject(json.replace(pair[0],pair[1]));
        reject(json+json);reject(json.replace("}",",}"));reject(json.replace("\"blur\":8,",""));reject("//\n"+json);reject(json+"\u0000");
        String padded=json+new String(new char[ThemeFile.LIMIT-json.length()]).replace('\0',' ');
        check(read(padded).strength==80);reject(padded+" ");
        try{ThemeFile.read(new ByteArrayInputStream(new byte[]{(byte)0xc0,(byte)0x80}));throw new AssertionError();}catch(java.nio.charset.CharacterCodingException expected){tests++;}
        System.out.println("THEME_SHARING_OK checks="+tests);
    }
}
