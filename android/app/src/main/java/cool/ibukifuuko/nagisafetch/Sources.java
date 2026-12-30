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
    private final Recovery recovery;
    private Runnable reconnect;
    private String error;
    private static final ExecutorService BRIDGE=Executors.newSingleThreadExecutor();
    private static final Object ROOT_LOCK=new Object();
    private static Process running;
    private static int requestId=REQUEST;
    private static long now(){return android.os.SystemClock.elapsedRealtime();}
    Sources(Activity owner,Runnable changed){
        this.owner=owner;this.changed=changed;prefs=owner.getPreferences(0);
        recovery=new Recovery(selected()!=0&&prefs.getInt("verifiedSource",0)==selected(),prefs.getInt("failures",0));
        error=prefs.getString("sourceError","");
        if(selected()!=0&&!recovery.trusted&&error.isEmpty())error="没有成功连接记录，请在设置手动确认一次";
    }
    private void save(){prefs.edit().putInt("verifiedSource",recovery.trusted?selected():0)
        .putInt("failures",recovery.failures).putString("sourceError",error).apply();}
    int selected(){int n=prefs.getInt("source",0);return n>=0&&n<3?n:0;}
    int effective(){Link l=link;return l!=null&&l.ready?l.kind:0;}
    String policy(String local){Link l=link;return BootStatus.resolve(local,l!=null&&l.ready?l.mode:null);}
    boolean canRetry(){return selected()!=0&&link==null;}
    String status(){
        if(selected()==0)return "普通模式生效";
        if(effective()!=0)return NAMES[effective()]+"模式生效"+note;
        String phase=!recovery.active?"后台暂停":link!=null?note:reconnect!=null?
            ((recovery.remaining(now())+999)/1000)+" 秒后自动重连":recovery.failures>=6?"重试已达上限，请手动重试":"请手动重试";
        return "已选 "+NAMES[selected()]+" · 普通采样 · "+(error.isEmpty()?"":error+" · ")+phase;
    }
    void foreground(){
        if(recovery.enter())schedule();
        changed.run();
    }
    void leave(){
        if(!recovery.active)return;
        if(link!=null&&!link.ready&&link.pendingPermission){recovery.trusted=false;error="授权等待已中止";save();}
        recovery.leave();cancel();drop();
    }
    void select(int n){
        if(n<0||n>2||!recovery.active)return;
        recovery.choose();cancel();drop();error="";
        prefs.edit().putInt("source",n).putInt("verifiedSource",0).putInt("failures",0).remove("sourceError").apply();
        if(n!=0)connect(true);else changed.run();
    }
    private void connect(boolean manual){
        if(!recovery.active||selected()==0||link!=null||(!manual&&!recovery.trusted))return;
        Link fresh=new Link(selected(),manual);link=fresh;
        note=manual?"正在连接":"正在自动重连";
        main.postDelayed(fresh.timeout,30000);
        if(fresh.kind==2)fresh.verify();else fresh.ask();
        changed.run();
    }
    private void schedule(){
        cancel();
        long token=recovery.generation;
        reconnect=new Runnable(){public void run(){
            if(this!=reconnect||!recovery.current(token))return;
            long left=recovery.remaining(now());
            if(left==0){reconnect=null;connect(false);return;}
            main.postDelayed(this,(left-1)%1000+1);changed.run();
        }};reconnect.run();
    }
    private void cancel(){if(reconnect!=null)main.removeCallbacks(reconnect);reconnect=null;}
    private void drop(){Link l=link;link=null;if(l!=null)l.close();}
    private void fail(Link l,String reason,boolean retry){
        if(link!=l)return;
        drop();int delay=recovery.failed(retry,now());
        error=(retry&&recovery.flapping()?"短时频繁断线：":"")+reason;save();
        if(delay>0)schedule();else changed.run();
    }
    static final class Frame {
        final int source;final String text;final Object origin;
        Frame(int s,String t,Object o){source=s;text=t;origin=o;}
    }
    boolean accepts(Frame f){return f.source==effective()&&f.origin==link;}
    Frame read(){
        Link l=link;
        if(l!=null&&l.ready){
            try{
                String raw=l.flight.read(l.worker,l::readFrame,1800);
                if(l!=link)return null;
                if(raw==null){
                    main.post(()->{if(link!=l)return;
                        recovery.slow();note=" · 采样较慢，正在等待同一帧";changed.run();
                    });
                    return null;
                }
                long at=now();
                // A completed request can outlive the page that started it.
                if(at-l.frameAt>6000)return null;
                main.post(()->{if(link!=l)return;
                    int before=recovery.failures;recovery.sampled(at);if(before!=recovery.failures)save();
                    l.observe(raw);
                });
                return new Frame(l.kind,raw,l);
            }catch(InterruptedException x){Thread.currentThread().interrupt();return null;}
            catch(CancellationException|ExecutionException ignored){return null;}
            catch(TimeoutException x){l.problem(x);return null;}
        }
        return new Frame(0,LocalProbe.read(),l);
    }
    private final class Link implements ServiceConnection,Shizuku.OnRequestPermissionResultListener {
        final int kind;final boolean allowPermissionPrompt;
        final ExecutorService worker=Executors.newSingleThreadExecutor();
        final int request=++requestId;
        final Runnable timeout=this::expired;
        volatile boolean ready,closed,pendingPermission;volatile IBinder remote;volatile Process pipe;
        BufferedReader reader;OutputStream input;Shizuku.UserServiceArgs args;boolean listening;
        String mode=BootStatus.UNKNOWN;
        Link(int kind,boolean prompt){this.kind=kind;allowPermissionPrompt=prompt;pendingPermission=kind==2;}
        void expired(){if(!ready)fail(this,pendingPermission?"授权或握手等待超时（30 秒）":"服务连接或首帧超时",!pendingPermission);}
        void reject(String why,boolean retry){if(!closed)main.post(()->fail(this,why,retry));}
        // Submitted only from main. Unbind stays serialized behind any running bind.
        Future<?> bridgeTask;
        void bridge(Runnable action){if(!closed)bridgeTask=BRIDGE.submit(action);}
        void ask(){bridge(()->{
            if(closed)return;
            try{
                if(!Shizuku.pingBinder()){reject("Shizuku 服务未就绪",true);return;}
                if(Shizuku.getVersion()<11){reject("Shizuku 版本过低",false);return;}
                if(Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED){bind();return;}
                if(!allowPermissionPrompt){reject("Shizuku 未授权",false);return;}
                main.post(()->{
                    if(link!=this)return;
                    pendingPermission=true;note="等待 Shizuku 授权";
                    try{
                        Shizuku.addRequestPermissionResultListener(this);listening=true;
                        bridge(()->{if(!closed)try{Shizuku.requestPermission(request);}catch(RuntimeException e){reject("无法请求 Shizuku 授权",false);}});
                        changed.run();
                    }catch(RuntimeException e){reject("无法监听授权结果",false);}
                });
            }catch(RuntimeException e){problem(e);}
        });}
        void unlisten(){if(listening){listening=false;Shizuku.removeRequestPermissionResultListener(this);}}
        @Override public void onRequestPermissionResult(int code,int grant){
            if(code!=request)return;
            main.post(()->{
                if(link!=this||!listening)return;
                unlisten();pendingPermission=false;
                if(grant==PackageManager.PERMISSION_GRANTED){note="等待采样服务";bridge(this::bind);changed.run();}
                else fail(this,"Shizuku 授权被拒绝",false);
            });
        }
        void bind(){
            if(closed)return;
            try{
                args=new Shizuku.UserServiceArgs(new ComponentName(owner,ProbeService.class)).daemon(false).processNameSuffix("nfprobe").version(8).debuggable(false);
                Shizuku.bindUserService(args,this);
            }catch(RuntimeException e){problem(e);}
        }
        @Override public void onServiceConnected(ComponentName name,IBinder b){main.post(()->{if(link!=this||remote!=null)return;remote=b;verify();});}
        @Override public void onServiceDisconnected(ComponentName name){reject("Shizuku 已断开",true);}
        @Override public void onBindingDied(ComponentName name){reject("Shizuku 绑定失效",true);}
        @Override public void onNullBinding(ComponentName name){reject("不支持采样服务",false);}
        void observe(String raw){
            mode=BootStatus.resolve(BootStatus.fromFrame(raw),mode);
            note=raw.contains("failure=")?" · CPU 统计仍受限":"";changed.run();
        }
        void problem(Throwable e){
            if(e instanceof SecurityException||e.getCause() instanceof SecurityException){reject(NAMES[kind]+" 未授权或权限已撤销",false);return;}
            if(e instanceof UnsupportedOperationException){reject(NAMES[kind]+" 不支持采样服务",false);return;}
            if(kind==2&&pendingPermission){reject(pipe==null?"su 缺失或无法启动":"su 未通过授权或就绪检查",false);return;}
            reject(NAMES[kind]+(e instanceof TimeoutException?" 同一帧连续 3 次等待超时":
                e instanceof EOFException?" 管道提前结束":e instanceof android.os.DeadObjectException?
                " 采样服务进程已退出":" 采样服务或协议失败"),true);
        }
        void verify(){worker.execute(()->{
            try{
                if(kind==2){
                    synchronized(ROOT_LOCK){
                        if(closed)return;
                        if(running!=null&&running.isAlive()){reject("旧 Root 会话尚未退出",true);return;}
                        running=pipe=new ProcessBuilder("su","-c","/system/bin/sh").redirectErrorStream(true).start();
                        if(closed){pipe.destroyForcibly();return;}
                    }
                    reader=new BufferedReader(new InputStreamReader(pipe.getInputStream()));input=pipe.getOutputStream();
                    input.write(DeviceProbe.PROGRAM.getBytes(java.nio.charset.StandardCharsets.UTF_8));input.flush();
                    DeviceProbe.receive(reader,true);pendingPermission=false;
                }
                String proof=sample();if(proof==null||proof.isEmpty())throw new IOException();
                main.post(()->{if(link!=this)return;main.removeCallbacks(timeout);recovery.verified(now());ready=true;error="";save();observe(proof);});
            }catch(Exception e){problem(e);}
        });}
        final Recovery.Flight flight=new Recovery.Flight();
        volatile long frameAt;
        String readFrame()throws Exception{
            try{
                String value=sample();
                if(value==null||value.isEmpty())throw new IOException();
                frameAt=now();return value;
            }catch(Exception e){
                // A canceled page may no longer be waiting to observe the exception.
                if(!closed&&!flight.isClosed())problem(e);
                throw e;
            }
        }
        String sample()throws Exception{
            if(closed)throw new IOException();
            if(kind==1){
                if(!Shizuku.pingBinder())throw new IOException();
                if(Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED)throw new SecurityException();
                return ProbeService.sample(remote);
            }
            if(!pipe.isAlive())throw new EOFException();
            input.write(10);input.flush();return DeviceProbe.receive(reader,false);
        }
        void close(){
            closed=true;ready=false;main.removeCallbacks(timeout);
            if(bridgeTask!=null)bridgeTask.cancel(false);
            flight.close();worker.shutdownNow();unlisten();
            if(kind==1)BRIDGE.execute(()->{if(args!=null)try{Shizuku.unbindUserService(args,this,true);}catch(RuntimeException ignored){}});
            if(kind==2)new Thread(()->{
                synchronized(ROOT_LOCK){
                    Process p=pipe;if(p==null)return;
                    try{
                        if(p.isAlive())p.destroyForcibly();p.waitFor(500,TimeUnit.MILLISECONDS);
                    }catch(InterruptedException e){Thread.currentThread().interrupt();}
                    if(running==p&&!p.isAlive())running=null;
                }
                try{pipe.getOutputStream().close();}catch(IOException ignored){}
                try{pipe.getInputStream().close();}catch(IOException ignored){}
            },"nf-disconnect").start();
        }
    }
}
