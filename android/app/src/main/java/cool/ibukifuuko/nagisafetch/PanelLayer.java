package cool.ibukifuuko.nagisafetch;

import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import com.google.android.material.card.MaterialCardView;
import java.util.*;
import java.util.concurrent.*;

/** One fixed wallpaper per window. The blurred copy only shows through visible card outlines. */
final class PanelLayer extends Drawable {
    private final View host;
    private final ThemeWorkshop.Draft draft;
    private final PaneStyle style;
    private final ThemeBook colors;
    private final boolean night;
    private final float density;
    private final ArrayList<MaterialCardView> cards=new ArrayList<>();
    private final IdentityHashMap<TextView,Integer> texts=new IdentityHashMap<>();
    private final ArrayList<TextView> sections=new ArrayList<>();
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Path mask=new Path();
    private final RectF region=new RectF();
    private final int[] hostXY=new int[2], cardXY=new int[2];
    private Bitmap source,blurred;
    private TextView clock;
    private View shade,hint;
    private FrameLayout art;
    private LinearLayout details;
    private int position=-1,requested=-1,sequence,blurSize;
    private final Handler main=new Handler(Looper.getMainLooper());
    private static final ExecutorService BLUR=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"nf-wallpaper");t.setPriority(Thread.NORM_PRIORITY-1);return t;});
    private final Runnable refreshBlur=this::submit;
    PanelLayer(View host,ThemeArt images,ThemeWorkshop.Draft draft,boolean dark){
        this.host=host;this.draft=draft;style=draft.pane;night=dark;colors=draft.style;
        density=host.getResources().getDisplayMetrics().density;
        host.setBackground(this);
        host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){if(host.getBackground()==PanelLayer.this)queue();}
            public void onViewDetachedFromWindow(View v){
                main.removeCallbacks(refreshBlur);sequence++;requested=-1;
                v.removeOnAttachStateChangeListener(this);
            }
        });
        if(draft.wall!=null)images.load(draft.wall,1600,b->{
            if(host.getBackground()!=this)return;
            source=b;queue();invalidateSelf();
        });
    }
    private int dp(int n){return Math.round(density*n);}
    private int strength(){return draft.wall==null?0:draft.strength;}
    int actual(){return style.alpha(colors,night,strength());}
    private void capture(View v){
        if(v instanceof TextView && v!=hint && v!=clock){TextView t=(TextView)v;texts.put(t,t.getCurrentTextColor());}
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)capture(g.getChildAt(i));}
    }
    void bind(LinearLayout body){
        for(int i=0;i<body.getChildCount();i++){
            View v=body.getChildAt(i);
            if(v instanceof MaterialCardView){
                MaterialCardView card=(MaterialCardView)v;cards.add(card);capture(card);
                if(i>0 && body.getChildAt(i-1) instanceof MaterialCardView)card.setTag(R.id.nf_pane_adjacent,Boolean.TRUE);
            }else if(v instanceof TextView)sections.add((TextView)v);
        }
        View scroll=(View)body.getParent();
        if(scroll!=null)scroll.setOnScrollChangeListener((v,x,y,ox,oy)->invalidateSelf());
        body.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->invalidateSelf());
        sync();
    }
    void clock(TextView label,FrameLayout portrait,LinearLayout column,View shadow,View missing){
        clock=label;art=portrait;details=column;shade=shadow;hint=missing;moveClock();
    }
    private void moveClock(){
        if(clock==null||position==style.clock)return;
        position=style.clock;
        if(clock.getParent()!=null)((ViewGroup)clock.getParent()).removeView(clock);
        shade.setVisibility(View.GONE);
        FrameLayout.LayoutParams hp=(FrameLayout.LayoutParams)hint.getLayoutParams();
        hp.gravity=position==PaneStyle.TOP?Gravity.BOTTOM:Gravity.TOP;
        hp.bottomMargin=dp(6);hint.setLayoutParams(hp);
        if(position==PaneStyle.HIDDEN){clock.setVisibility(View.GONE);return;}
        clock.setVisibility(View.VISIBLE);clock.setPadding(dp(5),0,dp(5),0);
        if(position==PaneStyle.INFO){
            clock.setBackground(null);clock.setTextColor(colors.color(night,3));clock.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            details.addView(clock,0,new LinearLayout.LayoutParams(-1,dp(38)));
        }else{
            clock.setTextColor(Color.WHITE);clock.setGravity(Gravity.CENTER);
            GradientDrawable badge=new GradientDrawable();badge.setCornerRadius(dp(18));badge.setColor(0xac14151a);clock.setBackground(badge);
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,dp(36),(position==PaneStyle.TOP?Gravity.TOP:Gravity.BOTTOM)|Gravity.CENTER_HORIZONTAL);
            p.setMargins(dp(10),dp(9),dp(10),dp(9));art.addView(clock,p);
        }
    }
    void sync(){
        moveClock();int alpha=actual(),worst=PaneStyle.worst(colors,night,strength(),alpha);
        for(MaterialCardView card:cards){
            card.setRadius(dp(style.radius));card.setCardBackgroundColor((colors.surface(night)&0xffffff)|(Math.round(alpha*2.55f)<<24));
            card.setStrokeWidth(Math.max(1,Math.round(.65f*density)));
            card.setStrokeColor(style.glass&&strength()>0?(night?0x48ffffff:0x99ffffff):(night?0x22ffffff:0x16000000));
            if(Boolean.TRUE.equals(card.getTag(R.id.nf_pane_adjacent))){
                LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)card.getLayoutParams();
                if(p.topMargin!=dp(style.gap)){p.topMargin=dp(style.gap);card.setLayoutParams(p);}
            }
        }
        for(TextView section:sections){
            LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)section.getLayoutParams();
            section.setPadding(dp(8),dp(4),dp(8),dp(4));
            p.width=-2;p.topMargin=dp(style.gap);p.bottomMargin=dp(Math.min(10,style.gap/2));section.setLayoutParams(p);
        }
        for(Map.Entry<TextView,Integer> e:texts.entrySet())e.getKey().setTextColor(style.text(e.getValue(),night,worst));
        if(clock!=null && position==PaneStyle.INFO)clock.setTextColor(style.text(colors.color(night,3),night,worst));
        queue();invalidateSelf();host.invalidate();
    }
    private void queue(){
        if(source==null || getBounds().isEmpty() || host.getBackground()!=this)return;
        int amount=style.blurFor(strength(),actual());
        int w=source.getWidth(),h=source.getHeight();
        float sample=Math.min(1f,512f/Math.max(w,h));
        float fill=Math.max(getBounds().width()/(float)w,getBounds().height()/(float)h);
        int size=amount==0?0:PaneStyle.limit(Math.round(amount*density*sample/fill),1,40);
        if(size==requested)return;
        requested=size;sequence++;main.removeCallbacks(refreshBlur);
        if(size==0){blurred=null;blurSize=0;return;}
        if(size==blurSize && blurred!=null)return;
        main.postDelayed(refreshBlur,55);
    }
    private void submit(){
        if(host.getBackground()!=this || requested<=0 || source==null)return;
        final int id=sequence,size=requested;final Bitmap bitmap=source;
        BLUR.execute(()->{
            Bitmap output=null;
            try{
                float scale=Math.min(1f,512f/Math.max(bitmap.getWidth(),bitmap.getHeight()));
                int w=Math.max(1,Math.round(bitmap.getWidth()*scale)),h=Math.max(1,Math.round(bitmap.getHeight()*scale));
                Bitmap small=Bitmap.createScaledBitmap(bitmap,w,h,true);
                int[] pixels=new int[w*h],work=new int[w*h];small.getPixels(pixels,0,w,0,0,w,h);
                for(int i=0;i<2;i++){PaneStyle.pass(pixels,work,w,h,size);PaneStyle.pass(work,pixels,h,w,size);}
                output=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
            }catch(OutOfMemoryError|RuntimeException ignored){/* Keep the unblurred local background. */}
            final Bitmap result=output;
            main.post(()->{if(id==sequence && host.getBackground()==this){blurred=result;blurSize=size;invalidateSelf();}});
        });
    }
    @Override protected void onBoundsChange(Rect bounds){super.onBoundsChange(bounds);queue();}
    private void paint(Canvas canvas,Bitmap pixels){
        brush.setColor(colors.page(night));canvas.drawRect(getBounds(),brush);
        if(pixels!=null && strength()>0){region.set(getBounds());brush.setAlpha(Math.round(strength()*2.55f));ThemeArt.crop(canvas,pixels,region,brush,draft.wallFocus,source);}
    }
    @Override public void draw(Canvas c){
        paint(c,source);
        if(blurred==null||requested<=0||!style.glass||strength()==0)return;
        host.getLocationInWindow(hostXY);mask.rewind();boolean any=false;
        for(MaterialCardView card:cards){
            if(!card.isShown()||card.getWidth()==0)continue;
            card.getLocationInWindow(cardXY);int x=cardXY[0]-hostXY[0],y=cardXY[1]-hostXY[1];
            if(y>=getBounds().height()||y+card.getHeight()<=0)continue;
            float r=card.getRadius();mask.addRoundRect(x,y,x+card.getWidth(),y+card.getHeight(),r,r,Path.Direction.CW);any=true;
        }
        if(any){int saved=c.save();try{c.clipPath(mask);paint(c,blurred);}finally{c.restoreToCount(saved);}}
    }
    @Override public void setAlpha(int a){}
    @Override public void setColorFilter(ColorFilter f){}
    @Override public int getOpacity(){return PixelFormat.OPAQUE;}
}
