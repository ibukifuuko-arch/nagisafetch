package cool.ibukifuuko.nagisafetch;

import java.util.concurrent.*;

/** Main-thread policy. A handshake grants eligibility, not a fresh retry budget. */
final class Recovery {
    static final int LIMIT=5;
    private static final long WINDOW=30000, MAX_GAP=6000;
    int failures;
    boolean trusted,active;
    long generation,deadline;
    private long since,last,connected=-1;
    private int good,shortLinks;
    Recovery(boolean trusted,int failures){this.trusted=trusted;this.failures=failures;}
    boolean enter(){if(active)return false;active=true;return trusted&&failures<=LIMIT;}
    void leave(){active=false;generation++;connected=-1;shortLinks=0;}
    void choose(){generation++;trusted=false;shortLinks=failures=0;deadline=0;connected=-1;}
    boolean current(long token){return active&&generation==token;}
    void verified(long now){trusted=true;connected=since=last=now;good=0;deadline=0;}
    void slow(){since=-1;good=0;}
    void sampled(long now){
        if(!active||connected<0)return;
        // Time spent on an unsampled page is not evidence of a healthy session.
        if(since<0||now-last>MAX_GAP){since=now;good=0;}
        last=now;
        if(good<3)good++;
        if(good>=3&&now-since>=WINDOW)failures=shortLinks=0;
    }
    boolean flapping(){return shortLinks>=2;}
    int failed(boolean temporary,long now){
        generation++;deadline=0;
        if(connected>=0)shortLinks=now-connected<WINDOW?shortLinks+1:0;
        connected=-1;
        if(!temporary)trusted=false;
        if(!active||!trusted||failures>LIMIT||++failures>LIMIT)return 0;
        int seconds=1<<failures;deadline=now+seconds*1000L;return seconds;
    }
    long remaining(long now){return Math.max(0,deadline-now);}

    // One pipe/Binder transaction per link. A page owns only its wait, not the I/O.
    static final class Flight {
        private Future<String> pending;
        private boolean waiting,closed;
        private int misses;
        String read(ExecutorService worker,Callable<String> sample,long waitMs)
                throws InterruptedException,ExecutionException,TimeoutException {
            Future<String> task;
            synchronized(this){
                if(closed||waiting)throw new CancellationException();
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                if(pending==null)pending=worker.submit(sample);
                task=pending;waiting=true;
            }
            try{
                String value=task.get(waitMs,TimeUnit.MILLISECONDS);
                synchronized(this){
                    if(closed)throw new CancellationException();
                    pending=null;misses=0;
                }
                return value;
            }catch(TimeoutException e){
                synchronized(this){
                    if(closed)throw new CancellationException();
                    if(++misses<3)return null;
                    close();throw e;
                }
            }catch(ExecutionException e){close();throw e;}
            finally{synchronized(this){waiting=false;}}
        }
        synchronized boolean isClosed(){return closed;}
        synchronized void close(){
            closed=true;
            if(pending!=null)pending.cancel(true);
            pending=null;
        }
    }
}
