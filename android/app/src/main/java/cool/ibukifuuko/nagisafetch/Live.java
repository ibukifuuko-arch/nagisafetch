package cool.ibukifuuko.nagisafetch;
import java.io.*;
import java.util.Locale;

final class Live {
    static final String NA="不可用";
    private long[] prev;
    static String line(String path) throws IOException {
        try(BufferedReader r=new BufferedReader(new FileReader(path))) {return r.readLine();}
    }
    String load(String line) {
        long[] old=prev; prev=null;
        try {
            String[] a=line.trim().split("\\s+");
            if(!a[0].equals("cpu") || a.length<5)return NA;
            long[] now=new long[Math.min(8,a.length-1)];
            for(int j=0;j<now.length;j++) {
                now[j]=Long.parseLong(a[j+1]); if(now[j]<0)return NA;
            }
            prev=now;
            if(old==null || old.length!=now.length)return "采样中…";
            long total=0,idle=0;
            for(int j=0;j<now.length;j++) {
                long delta=now[j]-old[j]; if(delta<0)return NA;
                total+=delta; if(j==3 || j==4)idle+=delta;
            }
            return total>0?Math.round(100d*(total-idle)/total)+"%":NA;
        } catch(RuntimeException e){return NA;}
    }
    String cpu(){
        try{return load(line("/proc/stat"));}
        catch(IOException|SecurityException e){prev=null;return NA;}
    }
    static String frequency(){
        for(String node:new String[]{"scaling_cur_freq","cpuinfo_cur_freq"})try {
            long khz=Long.parseLong(line("/sys/devices/system/cpu/cpu0/cpufreq/"+node).trim());
            if(khz>0)return String.format(Locale.US,"%.1f MHz",khz/1000d);
        }catch(IOException|RuntimeException ignored){}
        return NA;
    }
    static int quote(int hour,int battery,int temp,int thermal){
        if(thermal>=3 || temp>=450)return 5;
        if(battery>=0 && battery<=20)return 4;
        return hour<6?3:hour<12?0:hour<18?1:hour<22?2:3;
    }
    static String soc(String model,String hardware){
        String raw=(model+" "+hardware).toLowerCase(Locale.US);
        if(raw.contains("mt6878"))return "天玑 7300 / 7400 系列（MT6878）";
        if(raw.contains("sm8650"))return "Snapdragon 8 Gen 3 (SM8650)";
        if(raw.contains("sm8550"))return "Snapdragon 8 Gen 2 (SM8550)";
        if(raw.contains("sm8475"))return "Snapdragon 8+ Gen 1 (SM8475)";
        return model.isEmpty() || model.equalsIgnoreCase("unknown")?hardware:model+" · "+hardware;
    }
}
