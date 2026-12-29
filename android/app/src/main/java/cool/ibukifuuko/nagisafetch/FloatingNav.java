package cool.ibukifuuko.nagisafetch;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.*;
import androidx.core.graphics.ColorUtils;
import java.util.function.IntConsumer;

/** One set of expansion weights drives item bounds, labels and sliding highlight. */
final class FloatingNav extends ViewGroup {
    private static final int[] IDS={1,2,4,3};
    private static final String[] TITLES={"首页","主题","详情","设置"};
    private static final int[] ICONS={R.drawable.ic_home,R.drawable.nav_grid,R.drawable.ic_settings,R.drawable.nav_gear};
    private final float[] weight={1,0,0,0}, start=new float[4];
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int selected,base,active,idle,highlight,disc,rim,opacity=255;
    private float pad,gap,small,extra;

    FloatingNav(Context context,IntConsumer pick){
        super(context);
        setWillNotDraw(false);
        setElevation(dp(3));
        setOutlineProvider(new ViewOutlineProvider(){
            @Override public void getOutline(View v,Outline o){
                o.setRoundRect(0,0,v.getWidth(),v.getHeight(),v.getHeight()/2f);
                o.setAlpha(.55f);
            }
        });
        setClipToOutline(true);
        for(int i=0;i<4;i++){
            Item item=new Item(context,i);
            item.setOnClickListener(v->pick.accept(v.getId()));
            addView(item,new LayoutParams(-2,-2));
        }
    }
    private float dp(float n){return n*getResources().getDisplayMetrics().density;}
    private boolean rtl(){return getLayoutDirection()==LAYOUT_DIRECTION_RTL ||
            getResources().getConfiguration().getLayoutDirection()==LAYOUT_DIRECTION_RTL;}
    int visual(int id){
        for(int i=0;i<4;i++)if(IDS[i]==id)return rtl()?3-i:i;
        throw new IllegalArgumentException("Invalid tab");
    }
    void palette(int surface,int accent,int ink,boolean dark){
        base=ColorUtils.blendARGB(surface,accent,.045f);
        active=accent;idle=ColorUtils.blendARGB(ink,accent,.21f);
        highlight=ColorUtils.blendARGB(surface,accent,dark?.23f:.15f);
        disc=ColorUtils.setAlphaComponent(ColorUtils.blendARGB(surface,accent,.08f),135);
        rim=dark?0x48ffffff:0xe6ffffff;
        invalidate();
    }
    void opacity(int value){if(opacity!=value){opacity=value;invalidate();}}
    void target(int id){
        System.arraycopy(weight,0,start,0,4);
        for(int i=0;i<4;i++){
            if(IDS[i]==id)selected=i;
            getChildAt(i).setSelected(IDS[i]==id);
        }
    }
    void progress(float p){
        for(int i=0;i<4;i++){
            weight[i]=start[i]*(1-p)+(i==selected?p:0);
            getChildAt(i).invalidate();
        }
        requestLayout();invalidate();
    }
    @Override protected void onMeasure(int w,int h){
        int limit=MeasureSpec.getMode(w)==MeasureSpec.UNSPECIFIED?Math.round(dp(288)):MeasureSpec.getSize(w);
        int width=Math.min(Math.round(dp(272)),Math.max(0,limit-Math.round(dp(12))));
        int height=resolveSize(Math.round(dp(68)),h);
        setMeasuredDimension(width,height);
        float spacing=Math.min(1f,Math.max(0f,(width-dp(232))/dp(40)));
        pad=dp(3+5*spacing);gap=dp(1+4*spacing);
        float usable=Math.max(0,width-2*pad-3*gap);
        small=Math.min(dp(48),usable*48/223);
        extra=usable-4*small;
        for(int i=0;i<4;i++)getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(Math.round(small+extra*weight[i]),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.min(height,Math.round(dp(52))),MeasureSpec.EXACTLY));
    }
    @Override protected void onLayout(boolean change,int l,int t,int r,int b){
        float x=pad;
        for(int i=0;i<4;i++){
            View v=getChildAt(i);int w=v.getMeasuredWidth(),h=v.getMeasuredHeight();
            int left=rtl()?getWidth()-Math.round(x)-w:Math.round(x),top=(getHeight()-h)/2;
            v.layout(left,top,left+w,top+h); x+=small+weight[i]*extra+gap;
        }
    }
    @Override protected void onDraw(Canvas c){
        float h=getHeight(),w=getWidth(),y=h/2;
        paint.setColor(ColorUtils.setAlphaComponent(base,opacity));
        c.drawRoundRect(0,0,w,h,y,y,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));paint.setColor(rim);
        float edge=dp(.5f);c.drawRoundRect(edge,edge,w-edge,h-edge,y,y,paint);
        paint.setStyle(Paint.Style.FILL);
        float index=0;
        for(int i=0;i<4;i++){
            index+=weight[i]*visual(IDS[i]);View v=getChildAt(i);
            paint.setColor(disc);paint.setAlpha(Math.round(Color.alpha(disc)*(1-weight[i])));
            c.drawCircle((v.getLeft()+v.getRight())/2f,y,small/2,paint);
        }
        float x=pad+index*(small+gap),radius=Math.min(y,dp(26));
        paint.setColor(highlight);c.drawRoundRect(x,y-radius,x+small+extra,y+radius,radius,radius,paint);
    }
    private final class Item extends View {
        final int i;
        final Drawable icon;
        final Paint text=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float size;
        Item(Context context,int index){
            super(context);i=index;icon=context.getDrawable(ICONS[i]).mutate();
            size=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,14,getResources().getDisplayMetrics());
            text.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            setId(IDS[i]);setContentDescription(TITLES[i]);setFocusable(true);
        }
        @Override public CharSequence getAccessibilityClassName(){return "android.widget.Button";}
        @Override protected void drawableStateChanged(){super.drawableStateChanged();invalidate();}
        @Override protected void onDraw(Canvas c){
            float f=weight[i],w=getWidth(),y=getHeight()/2f;
            int color=ColorUtils.blendARGB(idle,active,f);
            int side=Math.min(Math.round(dp(24)),Math.round(small*.54f));
            text.setTextSize(Math.min(size,Math.max(1,(small+extra-side-dp(14))/2.1f)));
            float label=text.measureText(TITLES[i]);
            float cx=w/2+(rtl()?1:-1)*f*(label+dp(6))/2;
            if(isPressed()||isFocused()){
                text.setColor(ColorUtils.setAlphaComponent(active,48));
                float radius=Math.min(w/2,y);c.drawRoundRect(0,y-radius,w,y+radius,radius,radius,text);
            }
            int x=Math.round(cx-side/2f),top=Math.round(y-side/2f);
            icon.setBounds(x,top,x+side,top+side);icon.setTint(color);icon.draw(c);
            if(f>.55f){
                text.setColor(color);text.setAlpha(Math.min(255,Math.round(255*(f-.55f)/.45f)));
                float offset=side/2f+dp(6);
                c.drawText(TITLES[i],rtl()?cx-offset-label:cx+offset,y-(text.ascent()+text.descent())/2,text);
            }
        }
    }
}
