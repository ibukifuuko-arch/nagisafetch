package cool.ibukifuuko.nagisafetch;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;

/** One serial worker owns the cache. Readers see only completely parsed, immutable tables. */
final class SocStore {
    static final String URL_RAW="https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/android/app/src/main/assets/soc.json";
    final SocCatalog builtin;
    private final File file;
    volatile SocCatalog active;
    SocStore(InputStream asset,File dir)throws IOException {
        file=new File(dir,"soc-schema1.json");
        try(InputStream in=asset){builtin=SocCatalog.parse(bytes(in));}
        active=builtin;
        if(file.isFile())try(InputStream in=new FileInputStream(file)){
            SocCatalog cached=SocCatalog.parse(bytes(in));
            if(cached.revision>builtin.revision && compatible(cached))active=cached;
        }catch(IOException ignored){/* Broken or interrupted cache: keep the packaged data. */}
    }
    private boolean compatible(SocCatalog other){
        return other.models.keySet().containsAll(builtin.models.keySet()) &&
            other.aliases.entrySet().containsAll(builtin.aliases.entrySet());
    }
    static byte[] bytes(InputStream in)throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];
        long start=System.nanoTime();int n;
        while((n=in.read(buf))!=-1){
            if(System.nanoTime()-start>TimeUnit.SECONDS.toNanos(15))throw new SocketTimeoutException();
            if(n>SocCatalog.LIMIT-out.size())throw new IOException("Catalog too large");
            out.write(buf,0,n);
        }
        return out.toByteArray();
    }
    boolean install(byte[] data)throws IOException {
        SocCatalog next=SocCatalog.parse(data);
        if(next.revision<=active.revision)return false;
        if(!compatible(next))throw new IOException("Missing bundled entries");
        File temp=File.createTempFile("soc-", ".part",file.getParentFile());
        try{
            try(FileOutputStream out=new FileOutputStream(temp)){out.write(data);out.getFD().sync();}
            Files.move(temp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            active=next;return true;
        }finally{if(temp.exists())temp.delete();}
    }
    void reset()throws IOException {Files.deleteIfExists(file.toPath());active=builtin;}
    String summary(){SocCatalog now=active;return (now==builtin?"内置":"本地缓存")+" r"+now.revision+" · "+now.models.size()+" 个平台";}
    boolean update()throws IOException {
        HttpsURLConnection c=(HttpsURLConnection)new URL(URL_RAW).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(5000);c.setReadTimeout(7000);
            c.setRequestProperty("Accept","application/json, text/plain");
            c.setRequestProperty("User-Agent","NagisaFetch-Android/SoC");
            if(c.getResponseCode()!=200 || c.getContentLengthLong()>SocCatalog.LIMIT)throw new IOException("Catalog unavailable");
            try(InputStream in=c.getInputStream()){return install(bytes(in));}
        }finally{c.disconnect();}
    }
}
