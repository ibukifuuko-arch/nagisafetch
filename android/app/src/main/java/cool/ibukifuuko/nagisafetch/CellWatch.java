package cool.ibukifuuko.nagisafetch;
import android.content.*;
import android.os.*;
import android.telephony.*;
import java.util.*;
import java.util.function.Consumer;

@SuppressWarnings("deprecation")
final class CellWatch extends BroadcastReceiver {
    private final Context context;
    private final Consumer<String> output;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TelephonyManager phone;
    private PhoneStateListener listener;
    private boolean closed,registered;
    private int state=-1;
    CellWatch(Context c,Consumer<String> out){
        context=c;output=out;
        try{
            phone=c.getSystemService(TelephonyManager.class);
            IntentFilter filter=new IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED);
            filter.addAction("android.intent.action.SIM_STATE_CHANGED");
            if(Build.VERSION.SDK_INT>=33)c.registerReceiver(this,filter,Context.RECEIVER_NOT_EXPORTED);
            else c.registerReceiver(this,filter);
            registered=true;
        }catch(RuntimeException ignored){}
        check.run();
    }
    private int status(){
        try{
            if(phone==null||!context.getPackageManager().hasSystemFeature("android.hardware.telephony"))return 0;
            if(android.provider.Settings.Global.getInt(context.getContentResolver(),"airplane_mode_on",0)!=0)return 1;
            return phone.getSimState()==TelephonyManager.SIM_STATE_READY?3:2;
        }catch(RuntimeException ignored){return 0;}
    }
    private final Runnable check=new Runnable(){public void run(){
        if(closed)return;
        if(state!=status())refresh();
        handler.postDelayed(this,2000);
    }};
    public void onReceive(Context c,Intent i){if(!closed)refresh();}
    private void detach(){
        PhoneStateListener old=listener;listener=null;
        if(old!=null)try{phone.listen(old,PhoneStateListener.LISTEN_NONE);}catch(RuntimeException ignored){}
    }
    void close(){closed=true;handler.removeCallbacksAndMessages(null);detach();if(registered){context.unregisterReceiver(this);registered=false;}}
    private void refresh(){
        detach();state=status();output.accept(state==1?"飞行模式":state==2?"SIM 未就绪":Live.NA);
        if(state!=3)return;
        try{
            listener=new PhoneStateListener(){
                public void onSignalStrengthsChanged(SignalStrength s){
                    if(closed||this!=listener)return;
                    if(status()!=3){refresh();return;}
                    try{
                        Map<String,Integer> values=new LinkedHashMap<>();
                        if(s!=null&&Build.VERSION.SDK_INT>=29)Modern.collect(s,values);
                        output.accept(s==null?Live.NA:Readings.signal(s.getLevel(),values));
                    }catch(RuntimeException ignored){output.accept(Live.NA);}
                }
            };
            phone.listen(listener,PhoneStateListener.LISTEN_SIGNAL_STRENGTHS);
        }catch(RuntimeException ignored){detach();output.accept("不可用或受限");}
    }
    @android.annotation.TargetApi(29)
    private static class Modern {
        static void collect(SignalStrength signal,Map<String,Integer> values){
            for(CellSignalStrength x:signal.getCellSignalStrengths()){
                if(x instanceof CellSignalStrengthLte)values.put("LTE",((CellSignalStrengthLte)x).getRsrp());
                else if(x instanceof CellSignalStrengthNr)values.put("NR",((CellSignalStrengthNr)x).getSsRsrp());
                else if(x instanceof CellSignalStrengthGsm)values.put("GSM",x.getDbm());
                else if(x instanceof CellSignalStrengthWcdma)values.put("WCDMA",x.getDbm());
                else if(x instanceof CellSignalStrengthTdscdma)values.put("TD-SCDMA",x.getDbm());
            }
        }
    }
}
