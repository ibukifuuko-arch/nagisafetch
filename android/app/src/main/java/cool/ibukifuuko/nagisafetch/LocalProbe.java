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
        File root=new File("/sys/devices/system/cpu");
        File[] cpus=null;
        try{cpus=root.listFiles(f->f.getName().matches("cpu[0-9]{1,3}"));}catch(SecurityException ignored){}
        // Directory enumeration and reads of individual nodes can have different policies.
        if(cpus==null || cpus.length==0){
            cpus=new File[Math.min(128,Runtime.getRuntime().availableProcessors())];
            for(int i=0;i<cpus.length;i++)cpus[i]=new File(root,"cpu"+i);
        }
        for(File cpu:cpus){
            String n=cpu.getName(), f=cpu+"/cpufreq/";
            String cur=first(f+"scaling_cur_freq");if(Metrics.khz(cur)<0)cur=first(f+"cpuinfo_cur_freq");
            put(b,n+".cur",cur);put(b,n+".min",first(f+"cpuinfo_min_freq"));put(b,n+".max",first(f+"cpuinfo_max_freq"));
        }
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
        GpuNodes gpu=GpuNodes.read();
        if(gpu.hz>=0){put(b,"gpuHz",Long.toString(gpu.hz));put(b,"gpuSource",gpu.source);}
        if(gpu.gedLoad)put(b,"loadSource","GED");
        if(gpu.load>=0)put(b,"gpuPct",Integer.toString(gpu.load));
        return b.toString();
    }
    static void supplementGpu(Metrics.Sample result){
        GpuNodes gpu=GpuNodes.read();
        if(gpu.hz>=0 && Live.NA.equals(result.value("GPU 频率")))
            result.fields.put("GPU 频率",gpu.clockText());
        if(gpu.load>=0 && Live.NA.equals(result.value("GPU 负载")))
            result.fields.put("GPU 负载",gpu.loadText());
    }
}
