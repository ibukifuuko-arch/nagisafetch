package cool.ibukifuuko.nagisafetch;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.*;
import android.util.LruCache;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** A single queue, bounded decodes, and one bitmap for all tiles using the same portrait. */
final class ThemeArt {
    interface Result {void receive(Bitmap b);}
    private final ContentResolver resolver;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Map<String,List<Result>> waiting=new HashMap<>();
    private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(18*1024){
        @Override protected int sizeOf(String k,Bitmap b){return Math.max(1,b.getAllocationByteCount()/1024);}
    };
    private boolean closed;
    private final Context app;
    ThemeArt(Context c){app=c.getApplicationContext();resolver=app.getContentResolver();}
    void close(){closed=true;worker.shutdownNow();waiting.clear();cache.evictAll();}
    static Uri uri(String s){
        if(s==null || s.isEmpty())return null;
        return Portraits.local(s)||Portraits.builtin(s)?Uri.parse(s):null;
    }
    void load(Uri uri,int side,Result result){
        if(closed || uri==null || uri(uri.toString())==null){result.receive(null);return;}
        final String key=side+":"+uri;
        Bitmap hit=cache.get(key);if(hit!=null){result.receive(hit);return;}
        List<Result> list=waiting.get(key);
        if(list!=null){list.add(result);return;}
        list=new ArrayList<>();list.add(result);waiting.put(key,list);
        worker.execute(()->{
            Bitmap decoded=null;
            try {decoded=decode(uri,side);}catch(IOException|RuntimeException|OutOfMemoryError ignored){}
            final Bitmap value=decoded;
            main.post(()->{
                if(closed)return;
                if(value!=null)cache.put(key,value);
                List<Result> callbacks=waiting.remove(key);
                if(callbacks!=null)for(Result cb:callbacks)cb.receive(value);
            });
        });
    }
    private Bitmap decode(Uri uri,int edge)throws IOException {
        int cast=Portraits.index(uri.toString());
        if(cast>=0){
            String asset=Portraits.asset(cast);
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
            try(InputStream in=app.getAssets().open(asset)){BitmapFactory.decodeStream(in,null,opts);}
            int max=Math.max(opts.outHeight,opts.outWidth);
            if(max>16000 || opts.outWidth<=0 || opts.outHeight<=0)return null;
            opts.inSampleSize=1;opts.inJustDecodeBounds=false;
            while(max/opts.inSampleSize>edge)opts.inSampleSize*=2;
            try(InputStream in=app.getAssets().open(asset)){return BitmapFactory.decodeStream(in,null,opts);}
        }
        if(Portraits.builtin(uri.toString())){
            Drawable art=app.getDrawable(Portraits.SCARF.equals(uri.toString())?R.drawable.nf_scarf:R.drawable.nf_tide).mutate();
            Bitmap out=Bitmap.createBitmap(edge*3/5,edge,Bitmap.Config.ARGB_8888);
            art.setBounds(0,0,out.getWidth(),edge);art.draw(new Canvas(out));return out;
        }
        if(Build.VERSION.SDK_INT>=28)return Modern.read(resolver,uri,edge);
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
        try(InputStream in=resolver.openInputStream(uri)){BitmapFactory.decodeStream(in,null,o);}
        int max=Math.max(o.outWidth,o.outHeight);
        if(o.outWidth<=0||o.outHeight<=0||max>40000)return null;
        o.inSampleSize=1;o.inJustDecodeBounds=false;
        while(max/o.inSampleSize>edge)o.inSampleSize*=2;
        try(InputStream in=resolver.openInputStream(uri)){return BitmapFactory.decodeStream(in,null,o);}
    }
    @android.annotation.TargetApi(28)
    private static final class Modern {
        static Bitmap read(ContentResolver r,Uri u,int edge)throws IOException {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(r,u),(decoder,info,src)->{
                int w=info.getSize().getWidth(),h=info.getSize().getHeight(),m=Math.max(w,h);
                if(m>40000 || w<=0 || h<=0)throw new IllegalArgumentException();
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                if(m>edge)decoder.setTargetSize(Math.max(1,w*edge/m),Math.max(1,h*edge/m));
            });
        }
    }
    static void crop(Canvas c,Bitmap b,RectF dst,Paint p){
        if(b==null||dst.isEmpty())return;
        crop(c,b,dst,p,Composition.CENTER,b);
    }
    static void crop(Canvas c,Bitmap b,RectF dst,Paint p,Composition focus,Bitmap reference){
        if(b==null||reference==null)return;
        Composition.Box box=focus.box(reference.getWidth(),reference.getHeight(),dst.width(),dst.height());
        if(box==null)return;
        float w=(float)(dst.width()/box.width),h=(float)(dst.height()/box.height);
        float x=dst.left-(float)(box.left*w),y=dst.top-(float)(box.top*h);
        int save=c.save();c.clipRect(dst);p.setFilterBitmap(true);
        c.drawBitmap(b,null,new RectF(x,y,Math.max(dst.right,x+w),Math.max(dst.bottom,y+h)),p);
        c.restoreToCount(save);
    }
    static final class Portrait extends android.widget.ImageView {
        final ThemeWorkshop.Draft owner;
        final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
        final RectF frame=new RectF();
        Bitmap bitmap;
        Portrait(Context context,ThemeWorkshop.Draft owner){super(context);this.owner=owner;}
        @Override protected void onDraw(Canvas canvas){
            if(bitmap==null){super.onDraw(canvas);return;}
            frame.set(0,0,getWidth(),getHeight());crop(canvas,bitmap,frame,paint,owner.focus(),bitmap);
        }
    }
    /** A real host background, also used by the glass navigation's existing backdrop pass. */
    final class Backdrop extends Drawable {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int paper;
        private Bitmap bitmap;
        private int amount;
        Backdrop(ThemeBook style,boolean dark,Uri image,int strength){
            paper=style.page(dark);amount=ThemeBook.clamp(strength);
            if(image!=null)load(image,1600,b->{bitmap=b;invalidateSelf();});
        }
        void amount(int n){amount=ThemeBook.clamp(n);invalidateSelf();}
        @Override public void draw(Canvas c){
            Rect bounds=getBounds();paint.setColor(paper);c.drawRect(bounds,paint);
            if(bitmap!=null && amount>0){paint.setAlpha(255*amount/100);crop(c,bitmap,new RectF(bounds),paint);}
        }
        @Override public int getOpacity(){return PixelFormat.OPAQUE;}
        @Override public void setAlpha(int v){}
        @Override public void setColorFilter(ColorFilter f){}
    }
}
