package cool.ibukifuuko.nagisafetch;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import java.io.*;
import java.util.concurrent.*;
import rikka.shizuku.Shizuku;

/** Foreground-only hardware source sessions with bounded, user-selected reconnects. */
final class Sources {
    static final String[] NAMES={"普通","Shizuku","Root"};
    private static final int REQUEST=507;
    private final Activity owner;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable changed;
    private volatile Link link;
    private final SharedPreferences prefs;
    private String note="";
    private boolean foreground;
    private boolean needsManual;
    private int reconnectAttempt;
    private Runnable reconnect;

    Sources(Activity owner,Runnable changed){
        this.owner=owner;this.changed=changed;prefs=owner.getPreferences(0);
        if(selected()!=0)note="返回前台会自动重连";
    }
    int selected(){int n=prefs.getInt("source",0);return n>=0&&n<3?n:0;}
    int effective(){Link l=link;return l!=null&&l.ready?l.kind:0;}
    String status(){
        int wanted=selected();
        if(wanted==0)return "普通模式生效";
        Link l=link;
        if(l!=null&&l.ready)return NAMES[l.kind]+"模式生效"+(note.isEmpty()?"":" · "+note);
        return "已选 "+NAMES[wanted]+" · "+(note.isEmpty()?"等待连接":note);
    }
    void foreground(){
        foreground=true;
        if(selected()!=0 && link==null && !needsManual)scheduleReconnect(0);
        changed.run();
    }
    void background(){
        foreground=false;cancelReconnect();
        if(link!=null)drop();
        if(selected()!=0){note="后台已暂停，返回前台自动重连";changed.run();}
    }
    void select(int n){
        cancelReconnect();drop();
        prefs.edit().putInt("source",n).apply();
        reconnectAttempt=0;needsManual=false;note="";
        if(n!=0 && foreground)connect(true);
        changed.run();
    }
    void leave(){background();}
    private void connect(boolean allowPermissionPrompt){
        if(!foreground || selected()==0)return;
        int wanted=selected();
        Link fresh=new Link(wanted,allowPermissionPrompt);link=fresh;
        note=allowPermissionPrompt?"正在连接 "+NAMES[wanted]:"正在自动重连 "+NAMES[wanted];
        main.postDelayed(fresh.timeout,30000);
        if(wanted==2)fresh.verify();else fresh.ask(allowPermissionPrompt);
        changed.run();
    }
    private void scheduleReconnect(long delay){
        if(!foreground || selected()==0 || needsManual)return;
        cancelReconnect();
        reconnect=()->{reconnect=null;if(foreground&&selected()!=0&&!needsManual&&link==null)connect(false);};
        main.postDelayed(reconnect,Math.max(0,delay));
        if(delay>0){note="将在 "+Math.max(1,Math.round(delay/1000f))+" 秒后自动重连";changed.run();}
    }
    private void scheduleAfterFailure(){
        if(!foreground||selected()==0||needsManual)return;
        int n=Math.min(reconnectAttempt++,5);
        long delay=n==0?2000L:(1L<<Math.min(n,4))*2000L;
        scheduleReconnect(delay);
    }
    private void cancelReconnect(){if(reconnect!=null){main.removeCallbacks(reconnect);reconnect=null;}}
    private void drop(){Link l=link;link=null;if(l!=null)l.close();}
    private void fail(Link l,String reason,boolean retry){
        if(link!=l)return;
        drop();note=reason;changed.run();
        if(retry)scheduleAfterFailure();
    }
    static final class Frame {final int source;final String text;Frame(int s,String t){source=s;text=t;}}
    Frame read(){
        Link l=link;
        if(l!=null && l.ready){
            try{
                String raw=l.worker.submit(l::sample).get(1800,TimeUnit.MILLISECONDS);
                if(raw!=null&&!raw.isEmpty()&&l==link)return new Frame(l.kind,raw);
                throw new IOException();
            }catch(InterruptedException x){Thread.currentThread().interrupt();return null;}
            catch(Exception x){main.post(()->fail(l,"连接中断，准备自动重连",true));}
        }
        return new Frame(0,LocalProbe.read());
    }
    private final class Link implements ServiceConnection,Shizuku.OnRequestPermissionResultListener {
        final int kind;final boolean allowPermissionPrompt;
        final ExecutorService worker=Executors.newSingleThreadExecutor();
        final Runnable timeout=()->fail(this,"连接超时，准备自动重连",true);
        volatile boolean ready,closed;volatile IBinder remote;volatile Process pipe;
        BufferedReader reader;OutputStream input;Shizuku.UserServiceArgs args;boolean listening;
        Link(int kind,boolean prompt){this.kind=kind;allowPermissionPrompt=prompt;}
        void ask(boolean prompt){
            try{
                if(!Shizuku.pingBinder()){fail(this,"Shizuku 未运行，稍后自动重连",true);return;}
                if(Shizuku.getVersion()<11){fail(this,"Shizuku 版本过旧，请手动重连",false);needsManual=true;return;}
                if(Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED){bind();return;}
                if(!prompt){fail(this,"Shizuku 未授权，点设置完成授权",false);needsManual=true;return;}
                Shizuku.addRequestPermissionResultListener(this);listening=true;Shizuku.requestPermission(REQUEST);
            }catch(RuntimeException e){fail(this,"Shizuku 不可用，稍后自动重连",true);}
        }
        @Override public void onRequestPermissionResult(int code,int grant){
            if(code!=REQUEST)return;
            main.post(()->{
                if(link!=this)return;
                if(listening){Shizuku.removeRequestPermissionResultListener(this);listening=false;}
                if(grant==PackageManager.PERMISSION_GRANTED)bind();
                else{needsManual=true;fail(this,"Shizuku 未授权，点设置完成授权",false);}
            });
        }
        void bind(){
            try{
                args=new Shizuku.UserServiceArgs(new ComponentName(owner,ProbeService.class)).daemon(false).processNameSuffix("nfprobe").version(7).debuggable(false);
                Shizuku.bindUserService(args,this);
            }catch(RuntimeException e){fail(this,"Shizuku 连接失败，稍后自动重连",true);}
        }
        @Override public void onServiceConnected(ComponentName name,IBinder b){main.post(()->{if(link!=this||remote!=null)return;remote=b;verify();});}
        @Override public void onServiceDisconnected(ComponentName name){main.post(()->fail(this,"Shizuku 已断开，准备自动重连",true));}
        void verify(){worker.execute(()->{
            try{
                if(kind==2){
                    if(closed)return;
                    Process p=new ProcessBuilder("su","-c",DeviceProbe.PROGRAM).redirectErrorStream(true).start();pipe=p;
                    if(closed){p.destroy();return;}reader=new BufferedReader(new InputStreamReader(p.getInputStream()));input=p.getOutputStream();
                }
                String proof=sample();if(proof==null||proof.isEmpty())throw new IOException();
                main.post(()->{if(link!=this)return;main.removeCallbacks(timeout);ready=true;reconnectAttempt=0;note=proof.contains("failure=")?"CPU 统计仍受限":"";changed.run();});
            }catch(Exception e){main.post(()->fail(this,kind==2?"su 不可用，准备自动重连":"Shizuku 读取失败，准备自动重连",true));}
        });}
        String sample()throws Exception{
            if(closed)throw new IOException();
            if(kind==1){if(!Shizuku.pingBinder()||Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED)throw new IOException();return ProbeService.sample(remote);}
            input.write(10);input.flush();StringBuilder data=new StringBuilder();boolean verified=false;
            while(data.length()<65536){String line=reader.readLine();if(line==null)break;if(line.equals("NF_ROOT")){verified=true;continue;}if(line.equals("NF_END")){if(verified)return data.toString();break;}if(verified)data.append(line).append('\n');}
            throw new IOException();
        }
        void close(){
            closed=true;ready=false;main.removeCallbacks(timeout);worker.shutdownNow();
            if(listening)Shizuku.removeRequestPermissionResultListener(this);
            if(args!=null)try{Shizuku.unbindUserService(args,this,true);}catch(RuntimeException ignored){}
            Process p=pipe;if(p!=null)new Thread(()->{try{p.getOutputStream().close();}catch(IOException ignored){}try{if(!p.waitFor(350,TimeUnit.MILLISECONDS))p.destroyForcibly();}catch(InterruptedException e){p.destroy();}try{p.getInputStream().close();}catch(IOException ignored){}} ,"nf-disconnect").start();
        }
    }
}
