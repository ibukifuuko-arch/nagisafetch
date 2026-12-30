package cool.ibukifuuko.nagisafetch;
import android.widget.*;
import android.view.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.util.TypedValue;

/** One binding per header; no activity-wide references to preview views. */
final class Brand extends LinearLayout {
    private final ThemeWorkshop.Draft draft;
    private final ThemeArt images;
    private final TextView title;
    private final ImageView icon;
    private Uri requested;
    private Bitmap bitmap;
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    Brand(MainActivity a,ThemeWorkshop.Draft d,ThemeArt art,boolean dark){
        super(a);draft=d;images=art;
        icon=new ImageView(a);addView(icon);
        title=new TextView(a);title.setTextColor(d.style.ink(dark));
        title.setMaxLines(1);title.setHorizontallyScrolling(false);
        title.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        addView(title,new LayoutParams(-2,-1));update();
    }
    // Fit against the parent's budget, never the previous wrap-content result.
    // Only then let LinearLayout pack and align the icon and caption as one group.
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        // Skip LinearLayout's unbounded baseline probe for a weighted child.
        if(title.getVisibility()!=GONE && MeasureSpec.getMode(widthSpec)!=MeasureSpec.UNSPECIFIED){
            int imageWidth=icon.getVisibility()==VISIBLE?icon.getLayoutParams().width:0;
            int w=Math.max(0,MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight()
                -title.getCompoundPaddingLeft()-title.getCompoundPaddingRight()-imageWidth);
            int h=MeasureSpec.getMode(heightSpec)==MeasureSpec.UNSPECIFIED?Integer.MAX_VALUE:
                MeasureSpec.getSize(heightSpec)-getPaddingTop()-getPaddingBottom()
                -title.getCompoundPaddingTop()-title.getCompoundPaddingBottom();
            android.text.TextPaint paint=new android.text.TextPaint(title.getPaint());
            CharSequence text=title.getText();
            int sp=27;
            for(;sp>12;sp--){
                paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,sp,getResources().getDisplayMetrics()));
                if(Math.ceil(android.text.Layout.getDesiredWidth(text,paint))>w)continue;
                android.text.StaticLayout line=android.text.StaticLayout.Builder.obtain(text,0,text.length(),paint,w)
                    .setIncludePad(title.getIncludeFontPadding()).setMaxLines(1).build();
                if(line.getHeight()<=h&&line.getLineEnd(0)==text.length()&&line.getLineWidth(0)<=w)break;
            }
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP,sp);
        }
        super.onMeasure(widthSpec,heightSpec);
    }
    void update(){
        if(!java.util.Objects.equals(requested,draft.logo)){
            requested=draft.logo;bitmap=null;icon.setImageDrawable(null);
            final Uri key=requested;
            if(key!=null)images.load(key,640,b->{if(key.equals(requested)){bitmap=b;render();}});
        }
        render();
    }
    private void render(){
        IdentityStyle m=draft.mark;
        int gravity=m.align==1?Gravity.CENTER_HORIZONTAL:m.align==2?Gravity.RIGHT:Gravity.LEFT;
        setGravity(Gravity.CENTER_VERTICAL|gravity);
        boolean solo=m.mode==IdentityStyle.IMAGE;
        icon.setLayoutParams(new LayoutParams(solo?-1:dp(44),dp(44)));
        icon.setScaleType(!solo||m.align==1?ImageView.ScaleType.FIT_CENTER:m.align==0?ImageView.ScaleType.FIT_START:ImageView.ScaleType.FIT_END);
        icon.setImageBitmap(bitmap);icon.setVisibility(m.image()&&bitmap!=null?VISIBLE:GONE);
        icon.setContentDescription(solo?m.title():null);
        title.setText(m.title().replace('\n',' ').replace('\r',' '));
        title.setGravity(Gravity.CENTER_VERTICAL|(icon.getVisibility()==VISIBLE?Gravity.LEFT:gravity));
        title.setPadding(icon.getVisibility()==VISIBLE?dp(8):0,0,0,0);
        title.setVisibility(m.caption(bitmap!=null)?VISIBLE:GONE);
        requestLayout(); // Refit even when the header bounds stayed the same.
    }
}
