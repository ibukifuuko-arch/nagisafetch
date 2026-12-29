package cool.ibukifuuko.nagisafetch;

import java.io.*;

/** The ordinary process and Shizuku user service read the same small allowlist. */
final class LocalProbe {
    private static String first(String f) {
        try {String s=Live.line(f);return s==null?"":s.trim();}
        catch(IOException|SecurityException e){return "";}
    }
    private static void put(StringBuilder b,String k,String v){
        if(!v.isEmpty() && v.length()<512)b.append(k).append('=').append(v).append('\n');
    }
    static String read(){
        StringBuilder b=new StringBuilder();
        try(BufferedReader r=new BufferedReader(new FileReader("/proc/stat"))){
            for(int i=0;i<=128;i++){
                String line=r.readLine();if(line==null||!line.startsWith("cpu"))break;
                String[] x=line.trim().split("\\s+",2);if(x.length==2)put(b,x[0],x[1]);
            }
        }catch(IOException|SecurityException e){
            String m=String.valueOf(e.getMessage());
            put(b,"failure",e instanceof SecurityException||m.contains("EACCES")||m.contains("EPERM")||m.contains("Permission denied")?Metrics.DENIED:Metrics.UNKNOWN);
        }
        File[] cpus=new File("/sys/devices/system/cpu").listFiles();
        if(cpus!=null)for(File cpu:cpus){
            String n=cpu.getName();if(!n.matches("cpu[0-9]{1,3}"))continue;
            String f=cpu+"/cpufreq/";
            String cur=first(f+"scaling_cur_freq");if(cur.isEmpty())cur=first(f+"cpuinfo_cur_freq");
            put(b,n+".cur",cur);put(b,n+".min",first(f+"cpuinfo_min_freq"));put(b,n+".max",first(f+"cpuinfo_max_freq"));
        }else put(b,"cpu0.cur",first("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq"));
        try(BufferedReader r=new BufferedReader(new FileReader("/proc/meminfo"))){
            for(String line;(line=r.readLine())!=null;){
                if(!line.startsWith("SwapTotal:")&&!line.startsWith("SwapFree:"))continue;
                String[] a=line.split("\\s+");if(a.length==3 && a[2].equals("kB"))put(b,a[0],a[1]);
            }
        }catch(IOException|SecurityException ignored){}
        put(b,"zram",first("/sys/block/zram0/mm_stat"));
        for(String k:new String[]{"cycle_count","charge_full","charge_full_design"})put(b,k,first("/sys/class/power_supply/battery/"+k));
        File[] zones=new File("/sys/class/thermal").listFiles();
        if(zones!=null)for(File z:zones){
            if(!z.getName().matches("thermal_zone[0-9]{1,3}"))continue;
            String type=first(z+"/type");if(type.isEmpty())continue;
            put(b,"zone."+z.getName(),type+"|"+first(z+"/temp"));
        }
        String gpu="/sys/class/kgsl/kgsl-3d0/";
        put(b,"gpuPct",first(gpu+"gpu_busy_percentage"));
        String hz=first(gpu+"devfreq/cur_freq");
        File[] devices=new File("/sys/class/devfreq").listFiles();
        if(devices!=null)for(File f:devices){
            if(!hz.isEmpty())break;
            if(f.getName().matches(".*(gpu|mali).*"))hz=first(f+"/cur_freq");
        }
        put(b,"gpuHz",hz);return b.toString();
    }
}
