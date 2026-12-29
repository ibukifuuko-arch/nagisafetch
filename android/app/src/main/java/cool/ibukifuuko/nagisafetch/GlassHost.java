package cool.ibukifuuko.nagisafetch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.widget.FrameLayout;

/** Only page children are recorded. The controls are a sibling above this host. */
final class GlassHost extends FrameLayout {
    private final FloatingNav nav;
    private boolean enabled, unsupported;
    private Blur31 blur;

    GlassHost(Context context,FloatingNav nav){
        super(context);
        this.nav=nav;
    }
    void setGlass(boolean on){
        enabled=on;
        if(!on)blur=null;
        nav.opacity(on?233:255);
        invalidate();
    }
    @Override protected void onDetachedFromWindow(){
        blur=null;
        super.onDetachedFromWindow();
    }
    @Override protected void dispatchDraw(Canvas canvas){
        if(enabled && !unsupported && Build.VERSION.SDK_INT>=31 && canvas.isHardwareAccelerated()
                && nav.getWidth()>0 && nav.getHeight()>0){
            try {
                if(blur==null)blur=new Blur31();
                blur.draw(canvas);
                nav.opacity(158);
                return;
            }catch(RuntimeException | LinkageError unavailable){
                unsupported=true;
                blur=null;
            }
        }
        nav.opacity(enabled?233:255);
        super.dispatchDraw(canvas);
    }

    @android.annotation.TargetApi(31)
    private final class Blur31 {
        final RenderNode pages=new RenderNode("Pages");
        final RenderNode patch=new RenderNode("Dock backdrop");
        final Path capsule=new Path();
        final int radius=Math.max(1,Math.round(10*getResources().getDisplayMetrics().density));
        Blur31(){
            patch.setClipToBounds(true);
            patch.setRenderEffect(RenderEffect.createBlurEffect(radius,radius,Shader.TileMode.CLAMP));
        }
        void draw(Canvas dst){
            // Share the ordinary display list, not a bitmap or a second traversal of the page.
            pages.setPosition(0,0,getWidth(),getHeight());
            Canvas content=pages.beginRecording();
            try { GlassHost.super.dispatchDraw(content); }
            finally { pages.endRecording(); }

            // Only the nav footprint plus a sampling gutter is an effect layer.
            int l=nav.getLeft(), t=nav.getTop(), r=nav.getRight(), b=nav.getBottom();
            int x=Math.max(0,l-2*radius), y=Math.max(0,t-2*radius);
            patch.setPosition(x,y,Math.min(getWidth(),r+2*radius),Math.min(getHeight(),b+2*radius));
            Canvas crop=patch.beginRecording();
            try {
                crop.translate(-x,-y);
                getBackground().draw(crop);
                crop.drawRenderNode(pages);
            }finally { patch.endRecording(); }
            capsule.rewind();
            float round=(b-t)/2f;
            capsule.addRoundRect(l,t,r,b,round,round,Path.Direction.CW);
            dst.drawRenderNode(pages);
            int save=dst.save();
            try {
                dst.clipPath(capsule);
                dst.drawRenderNode(patch);
            }finally { dst.restoreToCount(save); }
        }
    }
}
