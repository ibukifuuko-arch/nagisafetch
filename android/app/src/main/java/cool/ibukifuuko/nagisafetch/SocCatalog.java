package cool.ibukifuuko.nagisafetch;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Untrusted downloads are data only. Never take paths, code or regexes from a catalog. */
final class SocCatalog {
    static final int LIMIT = 256 * 1024;
    private static final Pattern KEY = Pattern.compile("[A-Z][A-Z0-9]{2,23}");
    private static final Pattern DIGITS = Pattern.compile("[0-9]{4,6}");
    private static final Pattern LABEL = Pattern.compile("[\\p{L}\\p{N} .+()/（）_-]{1,72}");
    private static final Pattern PREFIX = Pattern.compile("(?<![A-Z0-9])(SM|MT|GS|EXYNOS|KIRIN)[ _-]+(?=[0-9])");
    private static final Pattern PART = Pattern.compile("(?<![A-Z0-9])([A-Z][A-Z0-9]{2,23})(?![A-Z0-9])");
    private static final Pattern QUALCOMM = Pattern.compile("(?:QUALCOMM(?: TECHNOLOGIES,? INC\\.?)?|QCOM|SNAPDRAGON)[ :_-]+([0-9]{4})(?:[-_](?:AA|AB|AC|AD))?");
    final int revision;
    final Map<String,String> models, aliases;
    private SocCatalog(int version, Map<String,String> names, Map<String,String> other) {
        revision=version; models=Collections.unmodifiableMap(names); aliases=Collections.unmodifiableMap(other);
    }
    private static void require(boolean valid) throws IOException {
        if(!valid)throw new IOException("Invalid catalog");
    }
    private static int positive(JsonReader r) throws IOException {
        require(r.peek()==JsonToken.NUMBER); String s=r.nextString();
        require(s.matches("[1-9][0-9]{0,8}"));return Integer.parseInt(s);
    }
    private static Map<String,String> table(JsonReader r,boolean aliases) throws IOException {
        Map<String,String> map=new LinkedHashMap<>();r.beginObject();
        while(r.hasNext()) {
            String k=r.nextName();require(map.size()<2048 && !map.containsKey(k));
            require(KEY.matcher(k).matches() || (aliases && DIGITS.matcher(k).matches()));
            require(r.peek()==JsonToken.STRING);String value=r.nextString();
            require(!value.trim().isEmpty() && value.equals(value.trim()));
            require((aliases?KEY:LABEL).matcher(value).matches());map.put(k,value);
        }
        r.endObject();return map;
    }
    static SocCatalog parse(byte[] data) throws IOException {
        require(data.length>0 && data.length<=LIMIT);
        String body=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
        try(JsonReader r=new JsonReader(new StringReader(body))) {
            r.setLenient(false); r.beginObject(); int revision=0,schema=0;
            Set<String> seen=new HashSet<>();Map<String,String> models=null,aliases=null;
            while(r.hasNext()) {
                String field=r.nextName();require(seen.add(field));
                switch(field){
                    case "schema": schema=positive(r);break;
                    case "revision": revision=positive(r);break;
                    case "models": models=table(r,false);break;
                    case "aliases": aliases=table(r,true);break;
                    default:throw new IOException("Unknown catalog field");
                }
            }
            r.endObject();require(r.peek()==JsonToken.END_DOCUMENT);
            require(schema==1 && revision>0 && models!=null && !models.isEmpty() && aliases!=null);
            for(Map.Entry<String,String> e:aliases.entrySet()){
                require(!models.containsKey(e.getKey()) && models.containsKey(e.getValue()));
                if(DIGITS.matcher(e.getKey()).matches())require(e.getValue().equals("SM"+e.getKey()));
            }
            return new SocCatalog(revision,models,aliases);
        }catch(IllegalStateException|IllegalArgumentException x){throw new IOException("Bad catalog structure",x);}
    }
    private static String clean(String raw){
        if(raw==null)return "";
        String s=raw.trim();return "unknown".equalsIgnoreCase(s)||"null".equalsIgnoreCase(s)?"":s;
    }
    static String fallback(String model,String hardware,String board){
        String m=clean(model),h=clean(hardware),b=clean(board);
        if(!m.isEmpty())return h.isEmpty()||m.equalsIgnoreCase(h)?m:m+" · "+h;
        return !h.isEmpty()?h:!b.isEmpty()?b:"未知平台";
    }
    private static boolean qualcomm(String maker){
        String m=clean(maker).toUpperCase(Locale.ROOT);
        return m.isEmpty()||m.equals("QCOM")||m.startsWith("QUALCOMM");
    }
    private String named(String raw){
        String text=PREFIX.matcher(clean(raw).toUpperCase(Locale.ROOT)).replaceAll("$1");
        Matcher token=PART.matcher(text);
        while(token.find()){
            String id=token.group(1),canonical=aliases.getOrDefault(id,id);
            if(models.containsKey(canonical)){
                String rest=text.substring(token.end());
                String suffix=canonical.startsWith("SM") && rest.matches("^[-_]A[A-D](?:$|[^A-Z0-9].*)")?"-"+rest.substring(1,3):"";
                return models.get(canonical)+" · "+canonical+suffix;
            }
        }
        return null;
    }
    String identify(String model,String hardware,String board,String maker){
        String[] fields={model,hardware,board};
        // A specific platform ID beats a bare number; never inspect the handset model or serial.
        for(String field:fields){String hit=named(field);if(hit!=null)return hit;}
        if(qualcomm(maker))for(String field:new String[]{model,hardware}){
            String s=clean(field).toUpperCase(Locale.ROOT);Matcher q=QUALCOMM.matcher(s);
            if(q.matches())s=q.group(1);
            if(!DIGITS.matcher(s).matches())continue;
            String id=aliases.get(s);if(id!=null)return models.get(id)+" · "+id;
        }
        return fallback(model,hardware,board);
    }
}
