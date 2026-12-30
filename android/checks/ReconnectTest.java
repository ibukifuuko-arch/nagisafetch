package cool.ibukifuuko.nagisafetch;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** JVM only: simulated time, streams and frames; never launch the probe. */
public final class ReconnectTest {
    static int count;
    static void check(boolean value){if(!value)throw new AssertionError("check "+(count+1));count++;}
    static void invalid(String text){
        try{DeviceProbe.receive(new StringReader(text),false);throw new AssertionError("accepted invalid frame");}
        catch(IOException expected){count++;}
    }
    static void flights()throws Exception{
        ExecutorService worker=Executors.newSingleThreadExecutor();
        try{
            Recovery.Flight f=new Recovery.Flight();
            AtomicInteger calls=new AtomicInteger();
            CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);
            Callable<String> delayed=()->{calls.incrementAndGet();started.countDown();release.await();return "late";};
            FutureTask<Boolean> page=new FutureTask<>(()->{
                try{f.read(worker,delayed,10000);return false;}catch(InterruptedException expected){return true;}
            });
            Thread waiter=new Thread(page);waiter.start();
            check(started.await(2,TimeUnit.SECONDS));
            try{f.read(worker,delayed,1);throw new AssertionError("duplicate wait");}
            catch(CancellationException expected){count++;}
            waiter.interrupt();check(page.get(2,TimeUnit.SECONDS));
            check(f.read(worker,delayed,5)==null);
            release.countDown();check("late".equals(f.read(worker,delayed,2000))&&calls.get()==1);
            CountDownLatch blocked=new CountDownLatch(1),stopped=new CountDownLatch(1);
            Callable<String> stuck=()->{
                calls.incrementAndGet();blocked.countDown();
                try{new CountDownLatch(1).await();return "unexpected";}finally{stopped.countDown();}
            };
            check(f.read(worker,stuck,5)==null);check(blocked.await(2,TimeUnit.SECONDS));
            check(f.read(worker,stuck,5)==null);
            try{f.read(worker,stuck,5);throw new AssertionError("unbounded wait");}
            catch(TimeoutException expected){count++;}
            check(stopped.await(2,TimeUnit.SECONDS)&&calls.get()==2);
            try{f.read(worker,delayed,5);throw new AssertionError("reopened");}
            catch(CancellationException expected){count++;}
            Recovery.Flight denied=new Recovery.Flight();
            try{denied.read(worker,()->{throw new SecurityException();},2000);throw new AssertionError();}
            catch(ExecutionException expected){check(expected.getCause() instanceof SecurityException);}
        }finally{worker.shutdownNow();}
    }
    public static void main(String[] args)throws Exception{
        Recovery r=new Recovery(false,0);
        check(!r.enter());check(r.failed(true,10)==0);
        r.choose();long now=100;
        for(int seconds:new int[]{2,4,8,16,32,0}){
            r.verified(now);
            r.sampled(now);r.sampled(now+2000);r.sampled(now+4000);
            now+=4500;
            check(r.failed(true,now)==seconds);
            check(r.flapping()==(seconds!=2));
            if(seconds==0)break;
            check(r.remaining(now+500)==seconds*1000-500);
            now+=seconds*1000;check(r.remaining(now)==0);
        }
        check(r.failures==6);r.leave();check(!r.enter());check(!new Recovery(true,6).enter());
        r.choose();r.verified(now);check(r.failed(true,now)==2);
        long token=r.generation;r.leave();check(!r.current(token));
        check(r.enter()&&!r.current(token)&&!r.enter()&&r.remaining(now+500)==1500);
        now+=2000;r.verified(now);
        for(int i=0;i<30000;i+=2000)r.sampled(now+i);
        r.sampled(now+29999);check(r.failures==1);
        r.sampled(now+=30000);check(r.failures==0);
        check(r.failed(true,now)==2);r.verified(now+=2000);
        r.sampled(now+=31000);check(r.failures==1);
        for(int i=0;i<14;i++)r.sampled(now+=2000);
        r.slow();r.sampled(now+=2000);check(r.failures==1);
        check(r.failed(false,now)==0&&!r.trusted);r.leave();check(!r.enter());
        r.choose();r.verified(now);r.leave();check(r.failed(true,now)==0);
        flights();
        for(String value:new String[]{"1","0\n","1\r\n","2","10","1x",""}){
            String raw=BootReader.node(new ByteArrayInputStream(value.getBytes(StandardCharsets.US_ASCII)));
            String expect=value.trim().equals("1")?"Enforcing":value.trim().equals("0")?"Permissive":"未知";
            check(expect.equals(BootStatus.enforce(raw)));
        }
        StringReader pipe=new StringReader("noise\nNF_READY\r\nenforce=0\nNF_ROOT\ncpu0.cur=700000\nenforce=1\nNF_END\nNF_ROOT\nenforce=0\nNF_END\n");
        check(DeviceProbe.receive(pipe,true).equals("NF_READY"));
        String first=DeviceProbe.receive(pipe,false),second=DeviceProbe.receive(pipe,false);
        check(new Metrics().parse(first).value("CPU0 频率").equals("700.0 MHz"));
        String mode=BootStatus.fromFrame(first);check(mode.equals("Enforcing"));
        check(BootStatus.resolve(BootStatus.fromFrame("enforce=?\n"),mode).equals(mode));
        check(BootStatus.resolve("未知",BootStatus.fromFrame(second)).equals("Permissive"));
        check(BootStatus.resolve("Disabled\n",mode).equals("Disabled"));
        check(BootStatus.resolve("未知",null).equals("未知"));
        invalid("NF_ROOT\nNF_END\n");invalid("NF_ROOT\nenforce=0\n");
        invalid("NF_ROOT\nenforce=1\nNF_ROOT\nenforce=0\nNF_END\n");
        invalid("NF_ROOT\n"+"x".repeat(65536)+"=1\nNF_END\n");
        System.out.println("ReconnectTest: "+count+" checks passed");
    }
}
