package cool.ibukifuuko.nagisafetch;
import java.util.*;
final class Readings {
    private long time=-1, cpu=-1;
    String sample(long now,long used){
        long dt=now-time, dc=used-cpu;
        boolean valid=time>=0 && cpu>=0 && now>time && used>=cpu;
        time=now;cpu=used;
        return valid?String.format(Locale.US,"%.1f%% · 单核 100%%，可超",100d*dc/dt):"采样中…";
    }
    static String signal(int bars,Map<String,Integer> db){
        if(bars<0||bars>4)return Live.NA;
        StringBuilder s=new StringBuilder("系统 "+bars+"/4");
        for(Map.Entry<String,Integer> e:db.entrySet()){
            int n=e.getValue();String tech=e.getKey();
            int min,max;
            switch(tech){
                case "LTE":min=-140;max=-43;break;
                case "NR":min=-156;max=-31;break;
                case "GSM":min=-113;max=-51;break;
                case "WCDMA":case "TD-SCDMA":min=-120;max=-24;break;
                default:continue;
            }
            if(n>=min&&n<=max)s.append("\n").append(tech).append(' ').append(n).append(" dBm");
        }
        if(s.indexOf("\n")<0)return bars==0?Live.NA:s+" · 制式/dBm 不可用";
        return s.toString();
    }
}
