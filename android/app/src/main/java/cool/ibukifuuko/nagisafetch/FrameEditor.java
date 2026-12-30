package cool.ibukifuuko.nagisafetch;

import android.app.Dialog;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.slider.Slider;

final class FrameEditor extends Dialog {
    final boolean wall;
    final Composition.Edit edit;
    final Slider zoom;
    final Stage stage;
    final ThemeWorkshop.Draft draft;
    static void open(MainActivity a,ThemeWorkshop.Draft d,boolean dark,ThemeArt images,boolean wall,Composition restored){
        if((!wall&&d.locked)||d.editor!=null||(wall?d.wall:d.portrait())==null)return;
        FrameEditor f=new FrameEditor(a,d,dark,wall);
        d.editor=f;
        if(restored!=null)f.change(restored);
        f.show();f.getWindow().setLayout(-1,-1);
        images.load(wall?d.wall:d.portrait(),wall?1600:960,b->{
            if(d.editor!=f||!f.isShowing())return;
            if(b==null){Toast.makeText(a,"图片不可用，请重新选择",Toast.LENGTH_SHORT).show();f.dismiss();return;}
            f.stage.bitmap=b;f.stage.invalidate();f.zoom.setEnabled(true);
        });
    }
    @Override public void dismiss(){if(draft!=null&&draft.editor==this)draft.editor=null;super.dismiss();}
    private FrameEditor(MainActivity a,ThemeWorkshop.Draft d,boolean dark,boolean background){
        super(a,dark?R.style.NightPanel:R.style.DayPanel);requestWindowFeature(Window.FEATURE_NO_TITLE);
        draft=d;wall=background;edit=new Composition.Edit(wall?d.wallFocus:d.artFocus);
        LinearLayout root=new LinearLayout(getContext());root.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(16*a.getResources().getDisplayMetrics().density);
        root.setBackgroundColor(d.style.surface(dark));root.setPadding(pad,pad,pad,pad);
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(pad+i.getSystemWindowInsetLeft(),pad+i.getSystemWindowInsetTop(),pad+i.getSystemWindowInsetRight(),pad+i.getSystemWindowInsetBottom());return i.consumeSystemWindowInsets();});
        String title=wall?"调整背景构图":"调整立绘构图";setTitle(title);
        TextView heading=new TextView(getContext());heading.setText(title);heading.setTextSize(20);heading.setTextColor(d.style.ink(dark));root.addView(heading);
        TextView help=new TextView(getContext());help.setText("单指拖动 · 双指缩放 · 1–4 倍");help.setTextColor(d.style.ink(dark));root.addView(help);
        View screen=a.getWindow().getDecorView();
        stage=new Stage(wall?Math.max(1,screen.getWidth())/(float)Math.max(1,screen.getHeight()):.62f);
        stage.setContentDescription(title+"，拖动移动，双指缩放");root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
        zoom=new Slider(getContext());zoom.setValueFrom(1);zoom.setValueTo(4);zoom.setValue((float)edit.value.zoom);zoom.setEnabled(false);zoom.setContentDescription("构图缩放倍数");
        zoom.addOnChangeListener((s,v,user)->{if(user)stage.move(0,0,0,0,v/edit.value.zoom,true);});root.addView(zoom);
        LinearLayout row=new LinearLayout(getContext());root.addView(row);
        for(String label:new String[]{"居中复位","取消","完成"}){
            MaterialButton b=new MaterialButton(getContext());b.setText(label);b.setMinWidth(0);b.setPadding(0,0,0,0);b.setMinHeight(3*pad);
            row.addView(b,new LinearLayout.LayoutParams(0,-2,1));
            b.setOnClickListener(v->{
                if(label.equals("居中复位")){change(Composition.CENTER);return;}
                if(label.equals("完成")){
                    if(stage.bitmap==null)return;
                    if(wall){d.wallFocus=edit.finish(true);d.layer.sync();}
                    else{d.artFocus=edit.finish(true);d.portraitView.invalidate();}
                }
                dismiss();
            });
        }
        setContentView(root);
    }
    private void change(Composition value){edit.value=value;zoom.setValue((float)value.zoom);stage.invalidate();}
    private final class Stage extends View {
        Bitmap bitmap;
        final float aspect;
        final RectF frame=new RectF();final Paint brush=new Paint(Paint.FILTER_BITMAP_FLAG);
        float px,py,span;
        Stage(float ratio){super(FrameEditor.this.getContext());aspect=ratio;}
        @Override protected void onSizeChanged(int w,int h,int ow,int oh){
            float width=Math.min(w,h*aspect),height=width/aspect;
            frame.set((w-width)/2,(h-height)/2,(w+width)/2,(h+height)/2);
        }
        @Override protected void onDraw(Canvas c){ThemeArt.crop(c,bitmap,frame,brush,edit.value,bitmap);}
        void move(float x,float y,float u,float v,double factor,boolean center){
            if(bitmap==null)return;
            if(center){x=u=frame.centerX();y=v=frame.centerY();}
            change(edit.value.gesture(bitmap.getWidth(),bitmap.getHeight(),frame.width(),frame.height(),x-frame.left,y-frame.top,u-frame.left,v-frame.top,factor));
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(bitmap==null||action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_UP)return true;
            int skip=action==MotionEvent.ACTION_POINTER_UP?e.getActionIndex():-1;
            int i=skip==0?1:0,j=i+1;if(j==skip)j++;
            float x=e.getX(i),y=e.getY(i),distance=0;
            if(j<e.getPointerCount()){
                distance=(float)Math.hypot(x-e.getX(j),y-e.getY(j));x=(x+e.getX(j))/2;y=(y+e.getY(j))/2;
            }
            if(action==MotionEvent.ACTION_MOVE)move(px,py,x,y,span>1&&distance>1?distance/span:1,false);
            px=x;py=y;span=distance;return true;
        }
    }
}
