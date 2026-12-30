package cool.ibukifuuko.nagisafetch;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** Runs only on the details worker, under the app UID. No shell or sampling link. */
final class BootReader {
    private static final String GETPROP="/system/bin/getprop";
    static BootStatus read(){
        return new BootStatus(output(GETPROP,"ro.boot.flash.locked"),
            output(GETPROP,"ro.boot.vbmeta.device_state"),
            output(GETPROP,"ro.boot.verifiedbootstate"),
            policy(),visibleSu());
    }
    static String node(){
        try(InputStream in=new java.io.FileInputStream("/sys/fs/selinux/enforce")){
            return node(in);
        }catch(IOException|SecurityException ignored){return null;}
    }
    static String node(InputStream in)throws IOException{
        StringBuilder raw=new StringBuilder();
        for(int i=0;i<8;i++){
            int c=in.read();if(c<0)return raw.toString().trim();
            if(c!='0'&&c!='1'&&c!='\r'&&c!='\n')return null;
            raw.append((char)c);
        }
        return null;
    }
    private static String policy(){
        String local=BootStatus.enforce(node());
        return BootStatus.UNKNOWN.equals(local)?BootStatus.policy(output("/system/bin/getenforce")):local;
    }
    private static Boolean visibleSu(){
        boolean denied=false;
        for(String path:new String[]{"/system/bin/su","/system/xbin/su","/sbin/su"}){
            if(Thread.currentThread().isInterrupted())return null;
            try{
                File file=new File(path);
                if(file.isFile()&&file.canExecute())return true;
            }catch(SecurityException e){denied=true;}
        }
        return denied?null:Boolean.FALSE;
    }
    private static String output(String... command){
        if(Thread.currentThread().isInterrupted())return null;
        Process child=null;
        try{
            child=new ProcessBuilder(command).redirectErrorStream(true).start();
            try(InputStream out=child.getInputStream()){
                child.getOutputStream().close();
                if(!child.waitFor(500,TimeUnit.MILLISECONDS)||child.exitValue()!=0)return null;
                // Both fixed tools return a single short value. Never parse a truncated prefix.
                byte[] data=new byte[96];int n=0;
                while(n<data.length){
                    int count=out.read(data,n,data.length-n);
                    if(count<0)return new String(data,0,n,StandardCharsets.UTF_8);
                    n+=count;
                }
                return null;
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();return null;}
        catch(IOException|RuntimeException e){return null;}
        finally{if(child!=null&&child.isAlive())child.destroyForcibly();}
    }
}
