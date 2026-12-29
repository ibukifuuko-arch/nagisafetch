package cool.ibukifuuko.nagisafetch;

import java.util.*;

/** Converts a fixed read-only hardware snapshot. No Android dependencies. */
final class Metrics {
    private final Map<String,Live> history=new HashMap<>();
    static final String UNKNOWN="不可用";
    static final String DENIED="访问受限";
    private static String clean(String x){return x==null?"":x.trim();}
    private static long num(String s){
        try{return Long.parseLong(clean(s));}catch(NumberFormatException x){return -1;}
    }
    private static String unit(double n,String u){return String.format(Locale.US,"%.1f %s",n,u);}
    private static String freq(String s){long k=num(s);return k>0 && k<20000000?unit(k/1000.,"MHz"):UNKNOWN;}
    private static String capacity(String s){long q=num(s);return q>=100000 && q<=100000000?Math.round(q/1000.)+" mAh":UNKNOWN;}
    private static String bytes(long b){return b>=0?unit(b/1048576.,"MiB"):UNKNOWN;}
    private static String temperatures(Map<String,String> data,String group){
        double peak=Double.NEGATIVE_INFINITY;
        for(Map.Entry<String,String> e:data.entrySet()) {
            if(!e.getKey().startsWith("zone."))continue;
            String[] x=e.getValue().split("\\|",2); if(x.length!=2)continue;
            String type=x[0].trim().toLowerCase(Locale.ROOT);
            if(!type.matches(".*(?:^|[-_ ])"+group+"(?:[0-9_ -].*|$)"))continue;
            try {long mc=Long.parseLong(x[1].trim());if(mc>=-40000 && mc<=150000 && Math.abs(mc)>=1000)peak=Math.max(peak,mc/1000.);}catch(NumberFormatException ignored){}
        }
        return Double.isInfinite(peak)?UNKNOWN:unit(peak,"°C");
    }
    static final class Sample {
        final Map<String,String> fields=new LinkedHashMap<>();
        final List<String> cores=new ArrayList<>();
        String value(String name){String result=fields.get(name);return result==null?UNKNOWN:result;}
    }
    Sample parse(String raw){
        Map<String,String> d=new LinkedHashMap<>();
        for(String line:raw.split("\n")){
            int i=line.indexOf('='); if(i>0)d.put(line.substring(0,i),line.substring(i+1).trim());
        }
        Sample s=new Sample(); Map<String,String> m=s.fields;
        for(int n=-1;n<128;n++){
            String k=n<0?"cpu":"cpu"+n;
            String text=d.get(k), khz=d.get(k+".cur");
            if(n>=0 && text==null && khz==null && !d.containsKey(k+".max")){history.remove(k);continue;}
            String load=d.containsKey("failure")?d.get("failure"):UNKNOWN;
            if(text!=null && !text.isEmpty())load=history.computeIfAbsent(k,z->new Live()).load("cpu "+text);
            else history.remove(k);
            if(n<0){m.put("CPU 使用率",load);continue;}
            String low=freq(d.get(k+".min")), high=freq(d.get(k+".max"));
            String range=UNKNOWN.equals(low)&&UNKNOWN.equals(high)?"":"\n范围  "+low+" – "+high;
            s.cores.add("CPU "+n+"     "+load+"   ·   "+freq(khz)+range);
        }
        m.put("CPU0 频率",freq(d.get("cpu0.cur")));
        for(String key:new String[]{"CPU","GPU","SoC"})m.put(key+" 热区",temperatures(d,key.toLowerCase(Locale.ROOT)));
        long hz=num(d.get("gpuHz"));m.put("GPU 频率",hz>=1000000 && hz<=5000000000L?unit(hz/1000000.,"MHz"):UNKNOWN);
        long load=num(clean(d.get("gpuPct")).replaceFirst("%$",""));m.put("GPU 负载",load>=0 && load<=100?load+"%":UNKNOWN);
        long cycles=num(d.get("cycle_count"));m.put("循环次数",cycles>=0?cycles+" 次":UNKNOWN);
        m.put("满充容量",capacity(d.get("charge_full")));m.put("设计容量",capacity(d.get("charge_full_design")));
        long st=num(d.get("SwapTotal:")), sf=num(d.get("SwapFree:"));
        m.put("Swap 已用",sf>=0 && st>=sf?bytes((st-sf)*1024)+" / "+bytes(st*1024):UNKNOWN);
        String[] mm=clean(d.get("zram")).split("\\s+");
        m.put("ZRAM0 实占",mm.length>=3?bytes(num(mm[2])):UNKNOWN);
        return s;
    }
}
