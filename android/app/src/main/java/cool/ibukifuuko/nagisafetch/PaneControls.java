package cool.ibukifuuko.nagisafetch;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import java.util.function.IntConsumer;

/** Preview stays in the upper viewport while controls scroll independently below. */
final class PaneControls {
    private final MainActivity a;
    private final ThemeWorkshop.Draft d;
    private final PaneStyle p;
    private final int base,ink,accent,soft;
    private final boolean night;
    private final LinearLayout tools;
    private final ScrollView sample;
    private final MaterialButton[] anchors=new MaterialButton[4];
    private TextView guard;
    private Slider blur;
    private int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    private PaneControls(MainActivity a,ThemeWorkshop.Draft edit,boolean night,LinearLayout tools,ScrollView sample){
        this.a=a;d=edit;p=d.pane;this.night=night;this.tools=tools;this.sample=sample;
        ink=d.style.ink(night);base=d.style.surface(night);accent=d.style.color(night,0);soft=ThemeBook.mix(base,accent,.12f);
    }
    static void mount(MainActivity a,LinearLayout root,ThemeWorkshop.Draft d,boolean dark,ThemeArt art,Runnable photo,Runnable wall,Runnable logo,Runnable rebuild,Runnable saveAs,Runnable export){
        FrameLayout frame=new FrameLayout(a);ScrollView scroller=new ScrollView(a);LinearLayout page=new LinearLayout(a);page.setOrientation(LinearLayout.VERTICAL);
        LinearLayout tools=new LinearLayout(a);tools.setOrientation(LinearLayout.VERTICAL);
        PaneControls panel=new PaneControls(a,d,dark,tools,scroller);
        int m=panel.dp(16);page.setPadding(m,panel.dp(10),m,m);scroller.addView(page);
        frame.addView(scroller,new FrameLayout.LayoutParams(-1,-1));root.addView(frame,new LinearLayout.LayoutParams(-1,0,.56f));
        d.layer=new PanelLayer(frame,art,d,dark);a.previewHome(page,d);
        ScrollView editor=new ScrollView(a);editor.setBackgroundColor(panel.base);editor.addView(tools);
        tools.setPadding(m,panel.dp(8),m,panel.dp(18));root.addView(editor,new LinearLayout.LayoutParams(-1,0,.44f));
        LinearLayout share=panel.row();tools.addView(share);
        panel.add(share,panel.button("另存为",saveAs),false);
        panel.add(share,panel.button("导出",export),true);
        tools.addView(panel.label("另存为保留本机配图；导出仅含配色、卡片、时钟和背景强度。",12,panel.ink));
        panel.render(photo,wall,rebuild,art);
        panel.identity(logo);
    }
    private TextView label(String s,int size,int color){TextView v=new TextView(a);v.setText(s);v.setTextSize(size);v.setTextColor(color);return v;}
    private LinearLayout row(){LinearLayout r=new LinearLayout(a);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    private void add(LinearLayout host,View v,boolean gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMarginStart(gap?dp(6):0);host.addView(v,lp);}
    private MaterialButton button(String title,Runnable run){
        MaterialButton b=new MaterialButton(a);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));b.setPadding(dp(4),dp(6),dp(4),dp(6));
        b.setAllCaps(false);b.setTextSize(14);b.setText(title);b.setBackgroundTintList(ColorStateList.valueOf(soft));b.setTextColor(accent);b.setCornerRadius(dp(20));b.setElevation(0);b.setOnClickListener(v->run.run());return b;
    }
    private void refresh(){
        d.layer.sync();
        if(guard!=null){int real=d.layer.actual();guard.setText(real>p.opacity&&d.strength>0?"为保证对比度，实际不透明度为 "+real+"%":"只模糊卡片下的壁纸，不模糊字和立绘。");}
        if(blur!=null)blur.setEnabled(p.glass && d.strength>0 && d.layer.actual()<100);
        for(int i=0;i<anchors.length;i++)if(anchors[i]!=null){
            boolean active=i==p.clock;anchors[i].setSelected(active);anchors[i].setTextColor(active?(night?0xff101217:0xffffffff):accent);
            anchors[i].setBackgroundTintList(ColorStateList.valueOf(active?accent:soft));
        }
    }
    private void toggle(String title,boolean start,java.util.function.Consumer<Boolean> change){
        MaterialSwitch sw=new MaterialSwitch(new ContextThemeWrapper(a,night?R.style.NightPanel:R.style.DayPanel));
        int[][] states={{android.R.attr.state_checked},{}};sw.setTrackTintList(new ColorStateList(states,new int[]{accent,soft}));
        sw.setThumbTintList(new ColorStateList(states,new int[]{base,ink}));sw.setTextColor(ink);sw.setTextSize(15);sw.setText(title);
        sw.setMinimumHeight(dp(48));sw.setChecked(start);sw.setOnCheckedChangeListener((b,on)->{change.accept(on);refresh();});tools.addView(sw,new LinearLayout.LayoutParams(-1,-2));
    }
    private Slider slider(String title,int min,int max,int initial,String unit,IntConsumer update,boolean showGap){
        LinearLayout r=row();TextView name=label(title,14,ink),val=label(initial+unit,14,accent);
        val.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));r.setPadding(dp(2),dp(6),dp(2),0);add(r,name,false);r.addView(val);tools.addView(r);
        Slider s=new Slider(a);s.setValueFrom(min);s.setValueTo(max);s.setStepSize(1);s.setValue(initial);s.setContentDescription(title);
        s.setTickVisible(false);s.setThumbTintList(ColorStateList.valueOf(accent));s.setTrackActiveTintList(ColorStateList.valueOf(accent));s.setTrackInactiveTintList(ColorStateList.valueOf(soft));s.setLabelFormatter(x->Math.round(x)+unit);
        s.addOnChangeListener((view,x,user)->{
            int n=Math.round(x);update.accept(n);val.setText(n+unit);refresh();
            if(showGap)sample.post(()->sample.fullScroll(View.FOCUS_DOWN));
        });tools.addView(s,new LinearLayout.LayoutParams(-1,dp(48)));return s;
    }
    private void identity(Runnable pick){
        tools.addView(label("首页标识 · 仅本主题，透明图片建议用 PNG",14,accent));
        EditText input=new EditText(a);input.setSingleLine();input.setHint("NagisaFetch");input.setContentDescription("首页标识文字");input.setTextColor(ink);input.setHintTextColor(accent);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(48)});
        input.setText(d.mark.text);tools.addView(input);
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int i,int n,int k){}
            public void onTextChanged(CharSequence s,int i,int n,int k){}
            public void afterTextChanged(android.text.Editable s){d.mark.text=s.toString();d.brand.update();sample.scrollTo(0,0);}
        });
        choices(new String[]{"文字","图片","图文","隐藏"},true);
        choices(new String[]{"靠左","居中","靠右"},false);
        LinearLayout buttons=row();tools.addView(buttons);
        add(buttons,button(d.logo==null?"选择标识图片":"更换标识图片",pick),false);
        if(d.logo!=null)add(buttons,button("移除图片",()->{d.logo=null;d.brand.update();buttons.removeAllViews();add(buttons,button("选择标识图片",pick),false);sample.scrollTo(0,0);}),true);
        tools.addView(label("图片缺失时显示文字。应用到首页后保存。",13,ink));
    }
    private void choices(String[] names,boolean mode){
        LinearLayout line=row();tools.addView(line);
        Runnable draw=()->{
            for(int i=0;i<line.getChildCount();i++){
                MaterialButton b=(MaterialButton)line.getChildAt(i);boolean on=i==(mode?d.mark.mode:d.mark.align);
                b.setSelected(on);b.setTextColor(on?base:accent);b.setBackgroundTintList(ColorStateList.valueOf(on?accent:soft));
            }
        };
        for(int i=0;i<names.length;i++){
            final int k=i;MaterialButton b=button(names[i],()->{if(mode)d.mark.mode=k;else d.mark.align=k;d.brand.update();sample.scrollTo(0,0);});
            b.setPadding(0,0,0,0);b.setMinWidth(0);add(line,b,i>0);
            b.setOnClickListener(v->{if(mode)d.mark.mode=k;else d.mark.align=k;draw.run();d.brand.update();sample.scrollTo(0,0);});
        }
        draw.run();
    }
    private void render(Runnable photo,Runnable wallpaper,Runnable rebuild,ThemeArt images){
        LinearLayout framing=row();
        if(!d.locked&&d.portrait()!=null)add(framing,button("调整立绘",()->FrameEditor.open(a,d,night,images,false,null)),false);
        if(d.wall!=null)add(framing,button("调整背景",()->FrameEditor.open(a,d,night,images,true,null)),framing.getChildCount()>0);
        tools.addView(label(d.style.subtitle+"  ·  上方是可滚动的示例",13,accent));
        LinearLayout anchorRow=row();
        TextView title=label("时钟位置",14,ink);title.setPadding(dp(2),dp(8),0,0);tools.addView(title);
        String[] options={"图外","顶部","底部","隐藏"};
        for(int i=0;i<4;i++){
            final int k=i;anchors[i]=button(options[i],()->{p.clock=k;sample.scrollTo(0,0);refresh();});
            anchors[i].setContentDescription("时钟："+options[i]);add(anchorRow,anchors[i],i!=0);
        }tools.addView(anchorRow);
        LinearLayout picks=row();
        if(d.locked)tools.addView(label("看板娘已锁定 · 请先在设置中解锁再修改立绘",13,accent));
        else add(picks,button(d.photo==null?"专属立绘":"更换立绘",photo),false);add(picks,button(d.wall==null?"全屏背景":"更换背景",wallpaper),true);tools.addView(picks);tools.addView(framing);
        if(d.wall!=null){
            slider("背景可见度",0,100,d.strength,"%",x->d.strength=x,false);
            slider("卡片不透明度",20,100,p.opacity,"%",x->p.opacity=x,false);
            toggle("玻璃卡片",p.glass,v->p.glass=v);
            blur=slider("壁纸模糊",0,24,p.blur," dp",x->p.blur=x,false);
            toggle("自适应文字对比",p.contrast,v->p.contrast=v);
            guard=label("",13,ink);tools.addView(guard);
        }else tools.addView(label("选择全屏背景后，可调卡片透明度和毛玻璃。",13,ink));
        slider("卡片圆角",0,36,p.radius," dp",x->p.radius=x,false);
        slider("卡片间距",0,28,p.gap," dp",x->p.gap=x,true);
        tools.addView(button("只恢复卡片与时钟",()->{d.pane=new PaneStyle();rebuild.run();}),new LinearLayout.LayoutParams(-1,-2));
        if(!d.locked&&d.photo!=null)tools.addView(button("改用通用立绘",()->{d.replace(false,null);rebuild.run();}),new LinearLayout.LayoutParams(-1,-2));
        if(d.wall!=null)tools.addView(button("清除本主题背景",()->{d.replace(true,null);rebuild.run();}),new LinearLayout.LayoutParams(-1,-2));
        refresh();
    }
}
