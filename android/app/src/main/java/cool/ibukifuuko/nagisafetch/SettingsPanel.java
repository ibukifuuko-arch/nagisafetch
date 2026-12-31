package cool.ibukifuuko.nagisafetch;

import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;
import com.google.android.material.bottomsheet.*;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.*;
import java.io.InputStream;

/** Compact summaries on the page; one task per sheet. */
final class SettingsPanel {
    private final MainActivity a;
    private final SharedPreferences prefs;
    private final Sources src;
    private final int ink,sub,primary,soft,base;
    private final boolean dark;
    private TextView channel,catalog;
    private static final String[] APPEAR={"跟随系统","浅色","深色"};
    SettingsPanel(MainActivity a,Sources src,boolean dark,int ink,int primary,int bg){
        this.a=a;this.src=src;this.dark=dark;this.ink=ink;this.primary=primary;base=bg;
        prefs=a.getPreferences(0);sub=ColorUtils.blendARGB(ink,bg,.32f);soft=ColorUtils.blendARGB(bg,primary,dark?.17f:.11f);
    }
    private int dp(int n){return Math.round(a.getResources().getDisplayMetrics().density*n);}
    private static LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w,h);}
    private LinearLayout box(boolean vertical){
        LinearLayout b=new LinearLayout(a);b.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if(!vertical)b.setGravity(Gravity.CENTER_VERTICAL);return b;
    }
    private TextView text(String value,int size,int color){
        TextView v=new TextView(a);v.setTextColor(color);v.setTextSize(size);v.setText(value);v.setIncludeFontPadding(false);
        v.setLineSpacing(dp(2),1);return v;
    }
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private ImageView icon(int id,boolean disc){
        ImageView v=new ImageView(a);v.setImageResource(id);v.setColorFilter(disc?primary:sub);
        if(disc){v.setBackground(bg(soft,14));v.setPadding(dp(9),dp(9),dp(9),dp(9));}
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;
    }
    private void click(View v,Runnable r){
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(primary,36)),null,new ColorDrawable(Color.WHITE)));
        v.setFocusable(true);v.setOnClickListener(w->r.run());
    }
    private MaterialCardView card(LinearLayout host,int color){
        MaterialCardView c=new MaterialCardView(a);c.setCardBackgroundColor(color);c.setRadius(dp(24));c.setCardElevation(0);c.setStrokeWidth(0);c.setClipToOutline(true);host.addView(c,lp(-1,-2));return c;
    }
    private LinearLayout group(LinearLayout root,String title){
        TextView h=text(title,13,primary);h.setTypeface(Typeface.create("sans-serif-medium",0));h.setPadding(dp(14),dp(21),dp(10),dp(9));root.addView(h);
        LinearLayout list=box(true);list.setPadding(0,dp(3),0,dp(3));card(root,base).addView(list);return list;
    }
    private TextView row(LinearLayout host,int res,String title,String desc,int end,Runnable action){
        LinearLayout b=box(false);b.setMinimumHeight(dp(66));b.setPadding(dp(14),dp(11),dp(12),dp(11));
        if(res!=0)b.addView(icon(res,true),lp(dp(40),dp(40)));
        LinearLayout labels=box(true);labels.setPadding(dp(res==0?2:13),0,dp(9),0);
        TextView name=text(title,16,ink);name.setTypeface(Typeface.create("sans-serif-medium",0));labels.addView(name);
        TextView summary=text(desc,13,sub);summary.setPadding(0,dp(4),0,0);
        if(!desc.isEmpty())labels.addView(summary);
        b.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        if(end!=0){ImageView next=icon(end,false);if(end==R.drawable.nf_check)next.setColorFilter(primary);b.addView(next,lp(dp(21),dp(21)));}
        if(action!=null)click(b,action);host.addView(b,lp(-1,-2));return summary;
    }
    void render(LinearLayout root,int mode,int theme,Uri portrait,String nick){
        MaterialCardView identity=card(root,soft);
        LinearLayout hero=box(false);hero.setPadding(dp(15),dp(16),dp(15),dp(16));identity.addView(hero);
        ImageView preview=new ImageView(a);preview.setBackground(bg(base,20));preview.setClipToOutline(true);
        preview.setImageResource(R.drawable.nf_dango);preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.addView(preview,lp(dp(72),dp(84)));a.portraitThumb(preview);
        LinearLayout meta=box(true);meta.setPadding(dp(15),0,dp(6),0);
        TextView name=text(nick,22,ink);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);name.setTypeface(Typeface.create("sans-serif-medium",0));
        meta.addView(text("设备昵称",12,primary));name.setPadding(0,dp(4),0,dp(5));meta.addView(name);meta.addView(text("Android "+android.os.Build.VERSION.RELEASE,13,sub));
        hero.addView(meta,new LinearLayout.LayoutParams(0,-2,1));hero.addView(icon(R.drawable.nf_pen,false),lp(dp(20),dp(20)));click(hero,()->editor(-1));
        LinearLayout personal=group(root,"个性化");
        row(personal,R.drawable.nf_photo,"立绘管理器","CLANNAD 角色与本地收藏",R.drawable.nf_arrow,a::managePortraits);
        row(personal,R.drawable.nf_photo,"看板娘",IdentityStyle.name(prefs.getString(IdentityStyle.NAME,""))+(a.lockedMascot()?" · 已锁定":" · 跟随主题"),R.drawable.nf_arrow,()->mascot(portrait));
        int count=0;for(int i=0;i<6;i++)if(!prefs.getString("quote"+i,"").isEmpty())count++;
        row(personal,R.drawable.nf_chat,"场景台词","已设置 "+count+" / 6 · 时段、电量与温度",R.drawable.nf_arrow,this::scenes);
        LinearLayout look=group(root,"外观");
        row(look,R.drawable.nf_palette,"主题工坊",ThemeBook.ALL[theme].title+" · "+ThemeBook.ALL[theme].subtitle,R.drawable.nf_arrow,a::openWorkshop);
        row(look,R.drawable.nf_moon,"明暗模式",APPEAR[mode],R.drawable.nf_arrow,()->choices(false,mode));
        addGlassSwitch(look);
        LinearLayout probe=group(root,"监测与权限");
        channel=row(probe,R.drawable.nf_pulse,"采样方式",sourceLabel(),R.drawable.nf_arrow,this::channels);
        catalog=row(probe,R.drawable.nf_bridge,"SoC 识别库",a.catalogInfo(),R.drawable.nf_arrow,this::catalogMenu);
        LinearLayout about=group(root,"其他");
        row(about,R.drawable.nf_info,"关于 NagisaFetch","版本、开源许可与在线更新",R.drawable.nf_arrow,()->a.openAbout());
        TextView foot=text("NagisaFetch · 0.9.2-beta4 (22)",12,sub);foot.setGravity(Gravity.CENTER);foot.setPadding(0,dp(22),0,dp(10));root.addView(foot);
    }
    private void addGlassSwitch(LinearLayout parent){
        LinearLayout row=box(false);row.setPadding(dp(14),dp(11),dp(12),dp(11));row.setMinimumHeight(dp(66));
        row.addView(icon(R.drawable.nf_glass,true),lp(dp(40),dp(40)));
        LinearLayout labels=box(true);labels.setPadding(dp(13),0,dp(6),0);
        TextView title=text("玻璃底栏",16,ink);title.setTypeface(Typeface.create("sans-serif-medium",0));labels.addView(title);
        String hint=android.os.Build.VERSION.SDK_INT>=31?"模糊底栏背后的内容":"半透明底色与高光";
        TextView description=text(hint,13,sub);description.setPadding(0,dp(4),0,0);labels.addView(description);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        com.google.android.material.materialswitch.MaterialSwitch toggle=
                new com.google.android.material.materialswitch.MaterialSwitch(new android.view.ContextThemeWrapper(a,dark?R.style.NightPanel:R.style.DayPanel));
        toggle.setContentDescription("玻璃底栏，"+hint);toggle.setMinimumHeight(dp(48));
        int[][] states={{android.R.attr.state_checked},{}};
        toggle.setThumbTintList(new ColorStateList(states,new int[]{base,sub}));
        toggle.setTrackTintList(new ColorStateList(states,new int[]{primary,soft}));
        toggle.setChecked(prefs.getBoolean(MainActivity.GLASS,true));
        toggle.setOnCheckedChangeListener((v,on)->a.setGlass(on));
        row.addView(toggle,lp(-2,-2));click(row,toggle::toggle);
        row.setFocusable(false);row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        parent.addView(row,lp(-1,-2));
    }
    private String sourceLabel(){return src.selected()==0?"普通模式 · 无需额外授权":src.status();}
    void refresh(){if(channel!=null)channel.setText(sourceLabel());}
    private void thumbnail(ImageView v,Uri uri){
        if(!"content".equals(uri.getScheme()))return;
        new Thread(()->{
            try{
                BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
                try(InputStream s=a.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(s,null,o);}
                if(o.outWidth<=0||o.outHeight<=0)return;
                o.inJustDecodeBounds=false;o.inSampleSize=1;
                while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>512)o.inSampleSize*=2;
                try(InputStream s=a.getContentResolver().openInputStream(uri)){
                    Bitmap b=BitmapFactory.decodeStream(s,null,o);if(b!=null)a.runOnUiThread(()->{if(v.isAttachedToWindow())v.setImageBitmap(b);});
                }
            }catch(Exception ignored){}
        },"nf-thumbnail").start();
    }
    private final class Sheet {
        final Context context=new android.view.ContextThemeWrapper(a,dark?R.style.NightPanel:R.style.DayPanel);
        final BottomSheetDialog dialog=new BottomSheetDialog(context);
        final LinearLayout items=box(true);
        Sheet(String title,String help){
            NestedScrollView scroller=new NestedScrollView(context);scroller.setBackground(bg(base,28));scroller.addView(items);
            items.setPadding(dp(10),dp(12),dp(10),dp(28));View handle=new View(a);handle.setBackground(bg(ColorUtils.setAlphaComponent(sub,90),4));
            LinearLayout.LayoutParams hp=lp(dp(36),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;items.addView(handle,hp);
            TextView h=text(title,22,ink);h.setPadding(dp(16),dp(19),dp(16),dp(8));items.addView(h);
            if(!help.isEmpty()){TextView hint=text(help,14,sub);hint.setPadding(dp(16),0,dp(16),dp(12));items.addView(hint);}
            dialog.setContentView(scroller);
            dialog.setOnShowListener(d->{
                FrameLayout sheet=dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
                if(sheet!=null)sheet.setBackgroundColor(Color.TRANSPARENT);
                dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);dialog.getBehavior().setSkipCollapsed(true);
            });
        }
        void option(int icon,String title,String subtitle,boolean selected,Runnable action){
            row(items,icon,title,subtitle,selected?R.drawable.nf_check:0,()->{dialog.dismiss();action.run();});
        }
        void actions(String ok,Runnable save){
            LinearLayout buttons=box(false);buttons.setPadding(dp(14),dp(12),dp(14),0);
            for(int i=0;i<2;i++){
                boolean positive=i==1;MaterialButton b=new MaterialButton(context);b.setText(positive?ok:"取消");b.setAllCaps(false);b.setMinWidth(0);b.setMinimumHeight(dp(52));
                b.setTextColor(positive?(dark?0xff17171a:Color.WHITE):primary);
                b.setBackgroundTintList(ColorStateList.valueOf(positive?primary:soft));b.setCornerRadius(dp(24));
                b.setOnClickListener(v->{dialog.dismiss();if(positive)save.run();});
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(positive)p.setMarginStart(dp(10));buttons.addView(b,p);
            }
            items.addView(buttons);
        }
        void show(){dialog.show();}
    }
    private void editor(int scene){
        boolean nick=scene<0;String key=nick?"nickname":"quote"+scene;
        Sheet s=new Sheet(nick?"设备昵称":MainActivity.scenes[scene],nick?"留空后使用系统型号":"留空时跳过这条台词");
        TextInputLayout box=new TextInputLayout(s.context);box.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        box.setHint(nick?"昵称":"台词");box.setBoxCornerRadii(dp(16),dp(16),dp(16),dp(16));box.setBoxStrokeColor(primary);box.setHintTextColor(ColorStateList.valueOf(primary));
        TextInputEditText input=new TextInputEditText(box.getContext());input.setTextColor(ink);input.setSingleLine(nick);
        if(!nick){input.setMinLines(2);input.setMaxLines(5);input.setGravity(Gravity.TOP|Gravity.START);}
        input.setText(prefs.getString(key,""));input.setSelection(input.length());box.addView(input,lp(-1,-2));
        LinearLayout.LayoutParams p=lp(-1,-2);p.setMargins(dp(14),dp(8),dp(14),0);s.items.addView(box,p);
        Runnable save=()->{prefs.edit().putString(key,input.getText().toString().trim()).apply();a.redrawSettings();if(!nick)scenes();};
        s.actions("保存",save);
        if(nick){input.setImeOptions(EditorInfo.IME_ACTION_DONE);input.setOnEditorActionListener((v,i,k)->{if(i!=EditorInfo.IME_ACTION_DONE)return false;s.dialog.dismiss();save.run();return true;});}
        s.dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        s.show();input.requestFocus();
    }
    private void scenes(){
        Sheet s=new Sheet("场景台词","过热优先，其次是低电量，最后按时段显示。");
        for(int i=0;i<6;i++){
            final int n=i;String value=prefs.getString("quote"+n,"");
            TextView preview=row(s.items,0,MainActivity.scenes[n],value.isEmpty()?"未设置":value,R.drawable.nf_arrow,()->{s.dialog.dismiss();editor(n);});
            preview.setMaxLines(1);preview.setEllipsize(TextUtils.TruncateAt.END);
        }s.show();
    }
    private void mascot(Uri uri){
        boolean locked=a.lockedMascot();
        Sheet s=new Sheet("看板娘",locked?"立绘和构图已固定。请先解锁再换图或调整构图。":"主题专属立绘优先，未设置时使用通用立绘。锁定将固定当前首页人物和构图。");
        s.option(R.drawable.nf_pen,"角色名",IdentityStyle.name(prefs.getString(IdentityStyle.NAME,"")),false,()->{
            Sheet form=new Sheet("角色名","留空恢复古河渚，不改变设备昵称。");
            TextInputEditText input=new TextInputEditText(form.context);input.setTextColor(ink);input.setSingleLine();input.setHint("古河渚");
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
            input.setText(prefs.getString(IdentityStyle.NAME,""));form.items.addView(input,lp(-1,-2));
            form.actions("保存",()->{prefs.edit().putString(IdentityStyle.NAME,input.getText().toString().trim()).apply();a.redrawSettings();});form.show();
        });
        com.google.android.material.materialswitch.MaterialSwitch pin=new com.google.android.material.materialswitch.MaterialSwitch(s.context);
        pin.setText("锁定当前看板娘");pin.setTextColor(ink);pin.setChecked(locked);pin.setPadding(dp(16),0,dp(16),0);
        pin.setOnCheckedChangeListener((v,on)->{s.dialog.dismiss();a.pinMascot(on);});s.items.addView(pin,lp(-1,dp(56)));
        if(!locked)s.option(R.drawable.nf_photo,"通用立绘",uri==null?"选择本地图片":"更换或移除",false,()->portrait(uri));
        s.show();
    }
    private void portrait(Uri uri){
        if(uri==null){a.managePortraits();return;}
        Sheet s=new Sheet("通用立绘","");s.option(R.drawable.nf_photo,"立绘管理器","专属优先，取消专属后可更换通用图",false,a::managePortraits);
        s.option(R.drawable.nf_remove,"移除立绘","不会删除原图",false,()->{Sheet c=new Sheet("移除当前立绘？","使用通用立绘的主题将显示三色团子，专属图和原文件不变。");c.actions("移除",a::clearPortrait);c.show();});s.show();
    }
    private void choices(boolean theme,int selected){
        String[] names=APPEAR;Sheet s=new Sheet(theme?"主题配色":"明暗模式","");
        for(int i=0;i<names.length;i++){final int pos=i;s.option(0,names[i],"",i==selected,()->a.setLook(theme,pos));}s.show();
    }
    void refreshCatalog(){if(catalog!=null)catalog.setText(a.catalogInfo());}
    private void catalogMenu(){
        Sheet sheet=new Sheet("SoC 识别库",a.catalogInfo()+"。识别在本机完成。仅点击检查更新时访问 CNB，下载公共型号表，不发送硬件读数。");
        sheet.option(R.drawable.nf_bridge,"检查更新","cnb.cool / ibukifuuko / nagisafetch",false,()->a.updateCatalog(false));
        if(a.canRestore())sheet.option(R.drawable.nf_remove,"恢复内置库","只删除下载的型号表",false,()->a.updateCatalog(true));
        sheet.show();
    }
    private void channels(){
        Sheet s=new Sheet("采样方式",src.status()+"。手动连接成功后才会自动恢复。授权由管理器决定。");
        if(src.canRetry())s.option(R.drawable.nf_pulse,"立即重试","重新确认并连接 "+Sources.NAMES[src.selected()],false,()->confirm(src.selected()));
        s.option(R.drawable.nf_pulse,"普通","使用应用自身权限",src.selected()==0,()->src.select(0));
        s.option(R.drawable.nf_bridge,"Shizuku","需先通过无线调试或 ADB 等方式启动服务",src.selected()==1,()->confirm(1));
        s.option(R.drawable.nf_guard,"Root","需设备已配置 su 和权限管理器",src.selected()==2,()->confirm(2));s.show();
    }
    private void confirm(int n){
        String scope=n==1?"将通过 Shizuku 用户服务读取硬件统计。":"将请求超级用户权限，运行固定的只读采样脚本。Root 授权本身不只限于读取。";
        Sheet s=new Sheet("连接 "+Sources.NAMES[n]+"？",scope+"\n\n仅读取 CPU、GPU、热区、内存、电池指标和 SELinux 状态。不写系统节点。拒绝或连接失败时使用普通模式。结束会话不等于撤销管理器中的授权。");
        s.actions("连接",()->src.select(n));s.show();
    }
}
