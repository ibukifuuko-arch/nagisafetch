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
    static long khz(String s){long k=num(s);return k>0 && k<20000000?k:-1;}
    static String freq(long k){return k>0?unit(k/1000.,"MHz"):UNKNOWN;}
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
        long peakCurrentKhz=-1;
        String value(String name){String result=fields.get(name);return result==null?UNKNOWN:result;}
    }
    Sample parse(String raw){
        Map<String,String> d=new LinkedHashMap<>();
        for(String line:raw.split("\n")){
            int i=line.indexOf('='); if(i>0)d.put(line.substring(0,i),line.substring(i+1).trim());
        }
        Sample s=new Sample(); Map<String,String> m=s.fields;
        Map<Long,StringJoiner> groups=new TreeMap<>(Collections.reverseOrder());
        for(int n=-1;n<128;n++){
            String k=n<0?"cpu":"cpu"+n;
            String text=d.get(k), current=d.get(k+".cur"), min=d.get(k+".min"), max=d.get(k+".max");
            if(n>=0 && text==null && current==null && min==null && max==null){history.remove(k);continue;}
            String load=d.containsKey("failure")?d.get("failure"):UNKNOWN;
            if(text!=null && !text.isEmpty())load=history.computeIfAbsent(k,z->new Live()).load("cpu "+text);
            else history.remove(k);
            if(n<0){m.put("CPU 使用率",load);continue;}
            long now=khz(current), low=khz(min), high=khz(max);
            if(high>0 && low>high)low=high=-1;
            s.peakCurrentKhz=Math.max(s.peakCurrentKhz,now);
            if(high>0)groups.computeIfAbsent(high,z->new StringJoiner(", ")).add(String.valueOf(n));
            String range=low<0 && high<0?UNKNOWN:freq(low)+" – "+freq(high);
            s.cores.add("CPU "+n+"   ·   当前 "+freq(now)+"\n范围  "+range+"\n负载  "+load);
        }
        StringJoiner summary=new StringJoiner("\n");
        groups.forEach((limit,ids)->summary.add(freq(limit)+" · CPU "+ids));
        m.put("最高频率分组",groups.isEmpty()?UNKNOWN:summary.toString());
        m.put("当前最高频率",freq(s.peakCurrentKhz));
        m.put("CPU0 频率",freq(khz(d.get("cpu0.cur"))));
        for(String key:new String[]{"CPU","GPU","SoC"})m.put(key+" 热区",temperatures(d,key.toLowerCase(Locale.ROOT)));
        GpuNodes gpu=GpuNodes.frame(d);
        m.put("GPU 频率",gpu.clockText());
        m.put("GPU 负载",gpu.loadText());
        long cycles=num(d.get("cycle_count"));m.put("循环次数",cycles>=0?cycles+" 次":UNKNOWN);
        m.put("满充容量",capacity(d.get("charge_full")));m.put("设计容量",capacity(d.get("charge_full_design")));
        long st=num(d.get("SwapTotal:")), sf=num(d.get("SwapFree:"));
        m.put("Swap 已用",sf>=0 && st>=sf?bytes((st-sf)*1024)+" / "+bytes(st*1024):UNKNOWN);
        String[] mm=clean(d.get("zram")).split("\\s+");
        m.put("ZRAM0 实占",mm.length>=3?bytes(num(mm[2])):UNKNOWN);
        return s;
    }
}
