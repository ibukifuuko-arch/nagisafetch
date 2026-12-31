package cool.ibukifuuko.nagisafetch;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import android.widget.*;
import android.content.res.ColorStateList;
import androidx.core.graphics.ColorUtils;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Locale;
import android.os.Handler;
import android.os.Looper;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private static final int PICK_IMAGE = 42;
    private ThemeWorkshop workshop;
    private ThemeWorkshop.Draft look;
    private boolean preview;
    boolean themeDark(){return dark;}
    void openWorkshop(){if(page!=2)showTab(2,true);}
    void openAbout(){startActivity(new Intent(this,AboutActivity.class));}
    void themeRemoved(){themeIndex=workshop.saved();build();}
    void acceptTheme(int index){
        themeIndex=index;page=1;build();
        positions[1]=0;final ScrollView visible=scroller;
        visible.post(()->{if(scroller==visible)visible.scrollTo(0,0);});
    }
    private int groupColor(String key){return look.style.color(dark,ThemeBook.group(key));}
    private boolean hasWall(){return look.wall!=null && look.strength>0;}
    // Build the actual home cards with isolated bindings. No sensor or permission requests in a preview.
    void previewHome(LinearLayout body,ThemeWorkshop.Draft edit){
        ThemeWorkshop.Draft original=look;
        java.util.Map<String,TextView> oldValues=new java.util.HashMap<>(values);
        java.util.Map<String,LinearProgressIndicator> oldBars=new java.util.HashMap<>(bars);
        values.clear();bars.clear();look=edit;preview=true;
        try{
            edit.brand=new Brand(this,edit,workshop.images,dark);
            body.addView(edit.brand,new LinearLayout.LayoutParams(-1,dp(52)));
            home(body);
            edit.layer.bind(body);
            show("clock",clockTime());
            meter("运行内存",5L<<30,8L<<30);meter("数据分区",94L<<30,256L<<30);meter("剩余电量",78,100);
            dialogue();
        }finally{
            values.clear();values.putAll(oldValues);bars.clear();bars.putAll(oldBars);look=original;preview=false;
        }
    }
    private int themeIndex;
    private Uri portraitUri;
    private LinearLayout screen;
    private boolean dark;
    private SettingsPanel settings;
    private Sources sources;
    private ScrollView scroller;
    private void sourceChanged(){
        if(settings!=null)settings.refresh();
        show("采样来源",sources.status());
        if(resumed&&page==4){
            show("Root 会话",BootStatus.rootSession(sources.effective()));
            showPolicy();
        }
        if(displayedFrame!=null&&!sources.accepts(displayedFrame)){
            displayedFrame=null;
            for(String key:new Metrics().parse("").fields.keySet())show(key,Live.NA);
            show("核列表",Live.NA);
            clearTrend();
        }
    }
    private Sources.Frame displayedFrame;
    private void showPolicy(){
        if(resumed&&page==4)show("SELinux",sources.policy(boot==null?BootStatus.UNKNOWN:boot.selinux));
    }
    void redrawSettings(){
        int y=scroller==null?0:scroller.getScrollY();build();
        ScrollView target=scroller;target.post(()->target.scrollTo(0,y));
    }
    void setLook(boolean theme,int n){
        if(theme){openWorkshop();return;}
        mode=n;getPreferences(0).edit().putInt("appearance",n).apply();redrawSettings();
    }
    void pinMascot(boolean on){workshop.lock(on);}
    boolean lockedMascot(){return getPreferences(0).getBoolean(IdentityStyle.LOCK,false);}
    private boolean blockPortrait(){
        if(!lockedMascot())return false;
        Toast.makeText(this,"请先在设置 → 看板娘中解锁立绘",Toast.LENGTH_SHORT).show();return true;
    }
    void clearPortrait(){
        if(blockPortrait())return;
        Uri old=portraitUri;portraitUri=null;getPreferences(0).edit().putLong("portraitEpoch",getPreferences(0).getLong("portraitEpoch",0)+1).remove("portrait").apply();
        workshop.releaseUnused(old);
        redrawSettings();
    }
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ScheduledExecutorService sampler;
    private BroadcastReceiver batteryReceiver;
    private boolean resumed;
    private int mode,level=-1,temp=Integer.MIN_VALUE,heat=-1;
    private final java.util.Map<String,TextView> values=new java.util.HashMap<>();
    private final java.util.Map<String,LinearProgressIndicator> bars=new java.util.HashMap<>();
    static final String[] scenes={"早晨 06–12","下午 12–18","晚上 18–22","夜间 22–06","低电 ≤20%","过热 ≥45°C 或热状态严重"};

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        sources=new Sources(this,this::sourceChanged);
        loadCatalog(0);
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        workshop=new ThemeWorkshop(this);themeIndex=workshop.saved();workshop.restore(state);
        android.content.SharedPreferences prefs=getPreferences(0);
        mode=prefs.getInt("appearance",prefs.contains("dark")?(prefs.getBoolean("dark",false)?2:1):0);
        String saved = getPreferences(0).getString("portrait", null);
        if (saved != null) portraitUri = ThemeArt.uri(saved);
        page = state == null ? 1 : state.getInt("page",1);
        build();
    }

    @Override protected void onResume() { super.onResume(); resumed=true; sources.foreground(); startLiveUpdates(); workshop.resume(); }
    @Override protected void onPause() { resumed=false; stopLiveUpdates(); boot=null; super.onPause(); }
    @Override protected void onStop(){sources.leave();super.onStop();}
    @Override protected void onDestroy() { workshop.close();sources.leave();stopLiveUpdates(); ui.removeCallbacksAndMessages(null); super.onDestroy(); }

    private int dp(int n) { return (int) (n * getResources().getDisplayMetrics().density + .5f); }
    private int accent() {return look.style.color(dark,0);}
    private TextView label(String value, float size, int color) {
        TextView view = new TextView(this);
        view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setPadding(0, dp(2), 0, dp(2));
        return view;
    }
    private GradientDrawable fill(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private MaterialCardView card() {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(surface());card.setRadius(dp(look.pane.radius));card.setCardElevation(0);card.setStrokeWidth(0);
        return card;
    }

    private int page = 1;
    private int surface() {return look.style.surface(dark);}
    private int tint(float amount){return ThemeBook.mix(surface(),accent(),amount);}
    private int ink(){return look.style.ink(dark);}
    private int muted(){return ThemeBook.mix(ink(),surface(),.27f);}
    private LinearLayout column(int padding) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(padding),dp(padding),dp(padding),dp(padding));
        return box;
    }
    private MaterialButton button(String caption, Runnable action) {
        MaterialButton b = new MaterialButton(this);
        b.setText(caption); b.setAllCaps(false);
        b.setBackgroundTintList(ColorStateList.valueOf(tint(.14f))); b.setTextColor(accent());
        b.setOnClickListener(v -> action.run()); return b;
    }
    private GlassHost tabHost;
    private FloatingNav nav;
    static final String GLASS = "glass_nav";

    void setGlass(boolean enabled) {
        getPreferences(0).edit().putBoolean(GLASS,enabled).apply();
        tabHost.setGlass(enabled);
    }
    private final Tab[] tabs = new Tab[5]; // menu ids 1..4
    private final int[] positions = new int[tabs.length];
    private static final int TAB_MOTION_MS = 320;
    private final android.view.animation.PathInterpolator tabEase =
            new android.view.animation.PathInterpolator(.26f, 0f, .12f, 1f);
    private android.animation.ValueAnimator motion;

    private final class Tab {
        final ScrollView view;
        final SettingsPanel panel;
        final java.util.Map<String,TextView> readings;
        final java.util.Map<String,LinearProgressIndicator> meters;

        Tab(ScrollView view) {
            this.view = view;
            panel = settings;
            readings = new java.util.HashMap<>(values);
            meters = new java.util.HashMap<>(bars);
        }
    }

    private void rememberScroll() {
        for (int id = 1; id < tabs.length; id++) {
            if (tabs[id] != null && tabs[id].view.isLaidOut()) {
                positions[id] = tabs[id].view.getScrollY();
            }
        }
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        rememberScroll();
        workshop.save(b);
        b.putIntArray("tabScroll", positions.clone());
        b.putInt("page",page); super.onSaveInstanceState(b);
    }

    @Override protected void onRestoreInstanceState(Bundle b) {
        super.onRestoreInstanceState(b);
        int[] saved = b.getIntArray("tabScroll");
        if (saved == null || saved.length != positions.length) return;
        System.arraycopy(saved,0,positions,0,positions.length);
        restoreScroll(scroller,page);
    }

    private void restoreScroll(ScrollView view,int id) {
        final int y=positions[id];
        if(y<=0) return;
        view.post(()->{
            if(tabs[id]!=null && tabs[id].view==view) view.scrollTo(0,y);
        });
    }

    private void createShell() {
        screen=column(0);
        screen.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i.consumeSystemWindowInsets();
        });
        FrameLayout stack=new FrameLayout(this);
        screen.addView(stack,new LinearLayout.LayoutParams(-1,-1));
        nav=new FloatingNav(this,id->{if(id!=page)showTab(id,true);});
        tabHost=new GlassHost(this,nav);
        stack.addView(tabHost,new FrameLayout.LayoutParams(-1,-1));
        FrameLayout.LayoutParams size=new FrameLayout.LayoutParams(-2,dp(68),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        size.bottomMargin=dp(12);
        stack.addView(nav,size);
        nav.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->tabHost.invalidate());
        setContentView(screen);screen.requestApplyInsets();
    }

    // First render and appearance/profile edits only, never an ordinary tab selection.
    private void build() {
        look=workshop.applied(themeIndex);
        dark=mode==2 || (mode==0 && (getResources().getConfiguration().uiMode & 48)==32);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if(page<1 || page>=tabs.length) page=1;
        if(screen==null) createShell();
        rememberScroll();
        interruptMotion();
        tabHost.removeAllViews();
        java.util.Arrays.fill(tabs,null);
        trend=null;
        scroller=null;
        screen.setBackgroundColor(look.style.page(dark));
        nav.palette(surface(),accent(),ink(),dark);
        look.layer=new PanelLayer(tabHost,workshop.images,look,dark);
        tabHost.setGlass(getPreferences(0).getBoolean(GLASS,true));
        showTab(page,false);
    }

    private void showTab(int id, boolean animate) {
        interruptMotion();
        final int from=page;
        stopLiveUpdates();
        values.clear();bars.clear();settings=null;
        page=id;
        if(tabs[id]==null){
            ScrollView view=new ScrollView(this);
            view.setVisibility(View.GONE);
            LinearLayout body=column(16);
            // Keep the viewport full height. Only the end of the scroll range clears the dock.
            body.setPadding(dp(16),dp(16),dp(16),dp(68+12+16));
            view.addView(body);
            populate(body);
            tabs[id]=new Tab(view);
            tabHost.addView(view,new FrameLayout.LayoutParams(-1,-1));
            restoreScroll(view,id);
        } else {
            Tab cached=tabs[id];
            values.putAll(cached.readings); bars.putAll(cached.meters);
            settings=cached.panel;
            if(settings!=null){settings.refresh();settings.refreshCatalog();}
        }
        scroller=tabs[id].view;
        if(page==4) show("SoC / CPU",socLine());
        show("采样来源",sources.status());
        startLiveUpdates();
        if(animate && resumed && tabHost.getWidth()>0 && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            animateTabs(from,id);
        } else settleTabs();
    }

    private void interruptMotion(){
        android.animation.ValueAnimator running=motion;
        motion=null; // cancel also delivers onAnimationEnd; keep current fractions for retargeting
        if(running!=null)running.cancel();
    }

    private void settleTabs(){
        for(Tab t:tabs)if(t!=null){
            boolean selected=t.view==scroller;
            t.view.setVisibility(selected?View.VISIBLE:View.GONE);
            t.view.setImportantForAccessibility(selected?View.IMPORTANT_FOR_ACCESSIBILITY_AUTO:View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            t.view.setTranslationX(0f);t.view.setAlpha(1f);
        }
        nav.target(page); nav.progress(1f);
    }

    private void animateTabs(int from,int to){
        nav.target(to);
        int direction=Integer.compare(nav.visual(to),nav.visual(from));
        final float travel=direction*Math.min(dp(64),tabHost.getWidth()*.18f);
        final float[] oldX=new float[tabs.length],oldAlpha=new float[tabs.length];
        if(scroller.getVisibility()!=View.VISIBLE){
            scroller.setTranslationX(travel);scroller.setAlpha(0f);scroller.setVisibility(View.VISIBLE);
        }
        scroller.bringToFront();
        for(int i=1;i<tabs.length;i++)if(tabs[i]!=null){
            View v=tabs[i].view;oldX[i]=v.getTranslationX();oldAlpha[i]=v.getAlpha();
            v.setImportantForAccessibility(i==to?View.IMPORTANT_FOR_ACCESSIBILITY_AUTO:View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        android.animation.ValueAnimator run=android.animation.ValueAnimator.ofFloat(0f,1f);
        motion=run;run.setDuration(TAB_MOTION_MS);run.setInterpolator(tabEase);
        run.addUpdateListener(anim->{
            if(motion!=anim)return;
            float p=anim.getAnimatedFraction();
            nav.progress(p);
            for(int i=1;i<tabs.length;i++){
                if(tabs[i]==null || tabs[i].view.getVisibility()!=View.VISIBLE)continue;
                View v=tabs[i].view;
                v.setTranslationX(oldX[i]*(1f-p)+(i==to?0f:-travel*.65f*p));
                v.setAlpha(i==to?oldAlpha[i]+(1f-oldAlpha[i])*p:oldAlpha[i]*(1f-p)*(1f-p));
            }
        });
        run.addListener(new android.animation.AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(android.animation.Animator anim){
                if(motion!=anim)return;
                motion=null;settleTabs();
            }
        });
        run.start();
    }

    private void populate(LinearLayout body) {
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4),dp(6),0,dp(16));
        String[] titles = {"", "NagisaFetch", "主题工坊", "设置", "详情"};
        TextView heading=label(titles[page],27,ink());
        heading.setSingleLine(true);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        heading.setAutoSizeTextTypeUniformWithConfiguration(15,27,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        header.addView(page==1?new Brand(this,look,workshop.images,dark):heading,new LinearLayout.LayoutParams(0,dp(52),1));
        if(page==1){
            ImageButton refresh=new ImageButton(this);
            refresh.setImageResource(android.R.drawable.ic_popup_sync);
            refresh.setImageTintList(ColorStateList.valueOf(accent()));
            refresh.setContentDescription("刷新系统信息");refresh.setTooltipText("刷新");
            refresh.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent(),48)),fill(tint(.12f),24),null));
            refresh.setScaleType(ImageView.ScaleType.FIT_CENTER);refresh.setPadding(dp(12),dp(12),dp(12),dp(12));
            refresh.setOnClickListener(v->{
                refreshHome();
                if(android.animation.ValueAnimator.areAnimatorsEnabled()){
                    v.animate().cancel();v.setRotation(0);v.animate().rotation(360f).setDuration(400).start();
                }
            });
            header.addView(refresh,new LinearLayout.LayoutParams(dp(48),dp(48)));
        }
        if(hasWall()){
            header.setBackground(fill(ColorUtils.setAlphaComponent(surface(),235),22));
            header.setPadding(dp(14),dp(5),dp(8),dp(5));
            LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.bottomMargin=dp(12);body.addView(header,hp);
        } else body.addView(header);
        if(page==1) home(body);
        if(page==2)workshop.render(body,themeIndex,dark,portraitUri);
        if(page==3){
            settings=new SettingsPanel(this,sources,dark,ink(),accent(),surface());
            // SettingsPanel indexes the immutable built-in palette list.
            settings.render(body,mode,ThemeBook.resolve(look.style.palette(),0),portraitUri,nickname());
        }
        if(page==4) details(body);
        if(page==1 || page==4)look.layer.bind(body);
    }
    private String clockTime(){
        String pattern=android.text.format.DateFormat.is24HourFormat(this)?"HH:mm":"hh:mm";
        return android.text.format.DateFormat.format(pattern,System.currentTimeMillis()).toString();
    }
    private String nickname(){
        String name=getPreferences(0).getString("nickname", "");return name.isEmpty()?Build.MODEL:name;
    }
    private void home(LinearLayout body) {
        MaterialCardView hero=card(); body.addView(hero);
        LinearLayout row=new LinearLayout(this); row.setPadding(dp(12),dp(12),dp(12),dp(12));hero.addView(row);
        FrameLayout art=new FrameLayout(this);art.setMinimumHeight(dp(242));art.setBackground(fill(tint(.36f),18));art.setClipToOutline(true);
        ThemeArt.Portrait image=new ThemeArt.Portrait(this,look);
        look.portraitView=image;
        final Uri portrait=look.portrait();
        image.setImageResource(R.drawable.nf_dango);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.addView(image,new FrameLayout.LayoutParams(-1,-1));
        View shade=new View(this);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0,0x11000000,0xb0000000}));art.addView(shade);
        TextView add=label(portrait==null?"＋  选立绘":"图片不可用",13,ink());add.setGravity(Gravity.CENTER);
        add.setBackground(fill(ColorUtils.setAlphaComponent(surface(),225),16));add.setVisibility(portrait==null&&!preview&&!look.locked?View.VISIBLE:View.GONE);
        FrameLayout.LayoutParams tip=new FrameLayout.LayoutParams(-1,dp(36),Gravity.TOP);tip.setMargins(dp(6),dp(6),dp(6),0);art.addView(add,tip);
        if(portrait!=null)workshop.images.load(portrait,960,bitmap->{
            if(bitmap==null){add.setVisibility(View.VISIBLE);return;}
            image.bitmap=bitmap;image.invalidate();add.setVisibility(View.GONE);
        });
        TextView clock=label("",24,ink());values.put("clock",clock);
        clock.setSingleLine(true);clock.setGravity(Gravity.CENTER);clock.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        clock.setAutoSizeTextTypeUniformWithConfiguration(12,24,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        String mascot=IdentityStyle.name(getPreferences(0).getString(IdentityStyle.NAME,""));
        art.setContentDescription(mascot+(look.locked?"，立绘已锁定":"，更换立绘"));
        if(!preview)art.setOnClickListener(v->managePortraits());
        row.addView(art,new LinearLayout.LayoutParams(0,-1,.44f));
        LinearLayout details=column(0);details.setPadding(dp(16),0,dp(2),0);details.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(details,new LinearLayout.LayoutParams(0,-2,.56f));
        TextView role=label(mascot,15,accent());role.setSingleLine();role.setEllipsize(android.text.TextUtils.TruncateAt.END);details.addView(role);
        look.layer.clock(clock,art,details,shade,add);
        long minutes=android.os.SystemClock.elapsedRealtime()/60000;
        String[][] fields={{"设备名称",nickname()},{"操作系统","Android "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT},{"处理器架构",Build.SUPPORTED_ABIS[0]},{"开机时长",minutes/60+" 小时 "+minutes%60+" 分"}};
        for(String[] field:fields){ TextView key=label(field[0],12,groupColor(field[0]));key.setPadding(0,dp(9),0,0);details.addView(key);TextView value=label(field[1],16,ink()); details.addView(value); if(field[0].equals("开机时长")) values.put("运行时间",value); }
        body.addView(sectionTitle("硬件状态",accent()));
        MaterialCardView status=card();LinearLayout metrics=column(18);status.addView(metrics);body.addView(status);
        usage(metrics,"运行内存"); usage(metrics,"数据分区"); usage(metrics,"剩余电量");
        TextView quote=label("",16,ink()); quote.setVisibility(View.GONE); values.put("quote",quote);metrics.addView(quote);
        if(preview){
            body.addView(infoCard(new String[][]{{"充电状态","放电中"},{"电池温度","32.0 °C"},{"系统热状态","正常"}}));
            return;
        }
        body.addView(infoCard(new String[][]{{"充电状态",Live.NA},{"电池温度",Live.NA},{"系统热状态",Live.NA},{"整机 CPU",Live.NA},{"本应用 CPU",Live.NA},{"CPU0 频率",Live.NA},{"采样来源",sources.status()}}));
        body.addView(sectionTitle("设备详情",accent()));
        body.addView(infoCard(new String[][]{{"型号",Build.MANUFACTURER+" "+Build.MODEL},{"内核",System.getProperty("os.version","Linux")},{"分辨率",resolution()}}));
    }
    private void details(LinearLayout body) {
        body.addView(sectionTitle("硬件与系统", accent()));
        body.addView(infoCard(new String[][]{
                {"SoC / CPU", socLine()},
                {"ABI", Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "unknown"},
                {"屏幕密度", getResources().getDisplayMetrics().densityDpi + " dpi"},
                {"刷新率", String.format(Locale.US, "%.1f Hz", getWindow().getWindowManager().getDefaultDisplay().getRefreshRate())},
                {"运行时间",Live.NA},{"开机清醒累计",Live.NA},{"开机深睡累计",Live.NA},{"深睡占比",Live.NA},
                {"运行内存",Live.NA},
                {"RAM 总量",Live.NA},{"可用内存",Live.NA},{"低内存阈值",Live.NA},
                {"整机 CPU",Live.NA},{"本应用 CPU",Live.NA},{"CPU0 频率",Live.NA}
        }));
        MaterialCardView sensors=infoCard(new String[][]{{"传感器",Live.NA}});
        sensors.setOnClickListener(v->showSensors());body.addView(sensors);
        body.addView(infoCard(new String[][]{{"蜂窝信号",Live.NA}}));
        body.addView(sectionTitle("启动与权限",accent()));
        body.addView(infoCard(new String[][]{
            {"Bootloader",BootStatus.UNKNOWN},{"Verified Boot",BootStatus.UNKNOWN},
            {"SELinux",BootStatus.UNKNOWN},{"su 文件",BootStatus.UNKNOWN},
            {"Root 会话",BootStatus.rootSession(sources.effective())},{"Shizuku",BootStatus.UNKNOWN}
        },"Root 会话未连接或 su 不可见，不代表设备未 Root。"));
        body.addView(sectionTitle("处理器与图形",accent()));
        body.addView(infoCard(new String[][]{{"采样来源",sources.status()},{"GPU 厂商",Live.NA},{"渲染器",Live.NA},
                {"OpenGL ES",Live.NA},{"GPU 频率",Live.NA},{"GPU 负载",Live.NA}}));
        body.addView(infoCard(new String[][]{{"Vulkan API",Live.NA},{"Vulkan 设备",Live.NA},
                {"驱动版本",Live.NA},{"设备扩展",Live.NA}},
                "首个 Vulkan 物理设备 · 点驱动版本查看原值，点设备扩展搜索列表。系统声明仅作 API 兜底。"));
        ((View)values.get("驱动版本").getParent()).setOnClickListener(v->graphics.driver(this));
        ((View)values.get("设备扩展").getParent()).setOnClickListener(v->graphics.extensions(this));
        body.addView(sectionTitle("CPU 频率趋势",accent()));
        body.addView(infoCard(new String[][]{{"最高频率分组",Live.NA},{"当前最高频率",Live.NA},{"有效样本平均",Live.NA}},
                "按各核上限分组。下图为可读核心当前最高频率，横轴为距最新采样的秒数。最近 30 次，缺测不连线、不计入平均。"));
        MaterialCardView plot=card();
        trend=new FrequencyTrend(this,groupColor("CPU0 频率"),muted());
        plot.addView(trend,new FrameLayout.LayoutParams(-1,dp(158)));body.addView(plot);
        body.addView(sectionTitle("各核心 · 负载与频率",accent()));
        MaterialCardView cores=card();TextView lines=label("采样中…",14,ink());lines.setPadding(dp(16),dp(16),dp(16),dp(16));
        lines.setLineSpacing(dp(3),1);values.put("核列表",lines);cores.addView(lines);body.addView(cores);
        body.addView(sectionTitle("热区 · 同类最高读数",accent()));
        body.addView(infoCard(new String[][]{{"CPU 热区",Live.NA},{"GPU 热区",Live.NA},{"SoC 热区",Live.NA}}));
        body.addView(sectionTitle("电池与温度", accent()));
        body.addView(infoCard(new String[][]{{"剩余电量",Live.NA},{"电池温度",Live.NA},{"充电状态",Live.NA},
                {"电池电流",Live.NA},{"电池电压",Live.NA},{"估计功率",Live.NA},
                {"系统热状态",Live.NA},{"循环次数",Live.NA},{"满充容量",Live.NA},{"设计容量",Live.NA}},
                "电池端估算：瞬时电流 × 最近上报电压。符号已按充电状态校正，正值充入、负值放出。"));
        body.addView(sectionTitle("存储",accent()));
        body.addView(infoCard(new String[][]{{"数据分区",Live.NA},{"可用空间",Live.NA},{"Swap 已用",Live.NA},{"ZRAM0 实占",Live.NA}}));
    }
    private static final java.util.concurrent.ExecutorService catalogIO=Executors.newSingleThreadExecutor();
    private SocStore store;
    private boolean catalogBusy;
    String catalogInfo(){return catalogBusy?"正在读取…":store==null?"内置库不可用，显示系统代号":store.summary();}
    boolean canRestore(){return !catalogBusy && store!=null && store.active!=store.builtin;}
    private String socLine(){
        String model=Build.VERSION.SDK_INT>=31?Build.SOC_MODEL:"";
        String vendor=Build.VERSION.SDK_INT>=31?Build.SOC_MANUFACTURER:"";
        String label=store==null?SocCatalog.fallback(model,Build.HARDWARE,Build.BOARD):
            store.active.identify(model,Build.HARDWARE,Build.BOARD,vendor);
        return label+" · "+Runtime.getRuntime().availableProcessors()+" 核";
    }
    void updateCatalog(boolean restore){loadCatalog(restore?2:1);}
    // Only an explicit action in Settings may access CNB. Page refreshes never do I/O.
    private void loadCatalog(int action){
        if(catalogBusy)return;
        catalogBusy=true;
        if(settings!=null)settings.refreshCatalog();
        Context context=getApplicationContext();
        catalogIO.execute(()->{
            SocStore loaded=null;String message="";
            try{
                java.io.File dir=context.getNoBackupFilesDir();
                loaded=new SocStore(context.getAssets().open("soc.json"),dir);
                if(action==1)message=loaded.update()?"识别库已更新":"已是最新版本";
                if(action==2){loaded.reset();message="已恢复内置识别库";}
            }catch(java.io.IOException|RuntimeException e){
                message=action==0?"识别库加载失败，使用系统代号":action==1?"更新失败，保留本地识别库":"恢复失败，保留原识别库";
            }
            final SocStore ready=loaded;final String result=message;
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                catalogBusy=false;if(ready!=null)store=ready;
                show("SoC / CPU",socLine());if(settings!=null)settings.refreshCatalog();
                if(!result.isEmpty()&&resumed)Toast.makeText(this,result,Toast.LENGTH_SHORT).show();
            });
        });
    }
    private void usage(LinearLayout box,String title){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label(title,14,ink()),new LinearLayout.LayoutParams(0,-2,1));
        TextView reading=label(Live.NA,13,groupColor(title)); row.addView(reading); box.addView(row);
        values.put(title,reading);
        LinearProgressIndicator track=new LinearProgressIndicator(this);track.setTrackThickness(dp(7));track.setTrackCornerRadius(dp(4));track.setIndicatorColor(look.style.bar(dark,ThemeBook.group(title)));track.setTrackColor(ThemeBook.mix(surface(),groupColor(title),.12f));bars.put(title,track);track.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,dp(7));size.setMargins(0,dp(6),0,title.equals("剩余电量")?dp(3):dp(16));box.addView(track,size);
    }
    private TextView sectionTitle(String title, int ignored){
        TextView t=label("✦ "+title,16,groupColor(title));t.setTypeface(null,1);
        if(hasWall()){
            t.setBackground(fill(ColorUtils.setAlphaComponent(surface(),238),14));t.setPadding(dp(10),dp(5),dp(10),dp(5));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.setMargins(0,dp(14),0,dp(7));t.setLayoutParams(p);
        }else t.setPadding(0,dp(20),0,dp(8));
        return t;
    }
    private MaterialCardView infoCard(String[][] rows) {return infoCard(rows,null);}
    private MaterialCardView infoCard(String[][] rows,String note) {
        MaterialCardView card = card(); LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(16), dp(8), dp(16), dp(8));
        for (String[] row : rows) { LinearLayout line = new LinearLayout(this); line.setGravity(Gravity.CENTER_VERTICAL); line.setMinimumHeight(dp(42)); line.addView(label(row[0], 14, groupColor(row[0])), new LinearLayout.LayoutParams(0, -2, 1)); TextView value = label(row[1], 14, ink()); values.put(row[0],value); value.setGravity(Gravity.END); line.addView(value, new LinearLayout.LayoutParams(0, -2, 2)); box.addView(line); }
        if(note!=null)box.addView(label(note,12,muted()));
        card.addView(box); return card;
    }
    private String resolution() { android.util.DisplayMetrics m = getResources().getDisplayMetrics(); return m.widthPixels + " × " + m.heightPixels + " px"; }
    private void show(String key,String text){
        if("CPU 使用率".equals(key)){
            key="整机 CPU";
            if(Live.NA.equals(text)||"读取失败".equals(text))text="受限或不可用";
        }
        TextView v=values.get(key);
        if(v!=null && !text.contentEquals(v.getText()))v.setText(text);
    }
    private void meter(String key,long used,long total){
        int pct=used<0 || total<=0 || used>total?-1:(int)Math.round(100d*used/total);
        String amount=total==100?"":String.format(Locale.US,"%.1f / %.1f GiB · ",used/1073741824d,total/1073741824d);
        show(key,pct<0?Live.NA:amount+pct+"%");
        LinearProgressIndicator bar=bars.get(key);
        if(bar!=null){bar.setVisibility(pct<0?View.INVISIBLE:View.VISIBLE);if(pct>=0)bar.setProgressCompat(pct,false);}
    }
    private void dialogue(){
        TextView v=values.get("quote"); if(v==null)return;
        int hour=java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        int scene=Live.quote(hour,level,temp,heat);
        String line=getPreferences(0).getString("quote"+scene,"");
        if(line.isEmpty() && scene==5)line=getPreferences(0).getString("quote"+Live.quote(hour,level,-1,-1),"");
        if(line.isEmpty())line=getPreferences(0).getString("quote"+Live.quote(hour,-1,-1,-1),"");
        show("quote",line);v.setVisibility(line.isEmpty()?View.GONE:View.VISIBLE);
    }
    private FrequencyTrend trend;
    private final GraphicsDetails graphics = new GraphicsDetails();
    private void showVulkan(VulkanStats v){
        graphics.stats=v;
        show("Vulkan API",v.api);show("Vulkan 设备",v.device);
        show("驱动版本",v.driver+(Live.NA.equals(v.driver)?"":" ›"));
        show("设备扩展",v.extensions+(v.entries==null?"":" ›"));
        graphics.refresh();
    }
    private void clearTrend(){
        if(trend!=null){trend.clear();show("有效样本平均",Live.NA);}
    }
    private void addTrend(long ms,long khz){
        if(trend!=null){trend.add(ms,khz);show("有效样本平均",trend.average());}
    }
    private int batteryMv=-1;
    private long batteryUa=Long.MIN_VALUE;
    private volatile int batteryStatus=-1;
    private int batterySign=1;
    private String sensorDetails;
    private android.app.Dialog sensorDialog;
    private void showSensors(){
        if(!resumed || page!=4 || sensorDialog!=null)return;
        sensorDialog=new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("传感器明细").setMessage(sensorDetails==null?Live.NA:sensorDetails)
                .setPositiveButton("关闭",null).setOnDismissListener(d->{if(sensorDialog==d)sensorDialog=null;}).show();
    }
    private void readSensors(ScheduledExecutorService session){
        try{
            java.util.List<Sensor> sensors=getSystemService(SensorManager.class).getSensorList(Sensor.TYPE_ALL);
            java.util.StringJoiner entries=new java.util.StringJoiner("\n\n");
            for(Sensor s:sensors){
                if(Thread.currentThread().isInterrupted())return;
                entries.add(s.getName()+"\n"+s.getVendor()+" · v"+s.getVersion()+"\n"+s.getStringType()+" (#"+s.getType()+")");
            }
            int count=sensors.size();String text=count==0?"未列出可见传感器":entries.toString();
            deliver(session,()->{sensorDetails=text;show("传感器",count+" 个 · 查看明细 ›");});
        }catch(RuntimeException ignored){deliver(session,()->show("传感器",Live.NA));}
    }
    private void showPower(){
        long ua=HardwareStats.oriented(batteryUa,batterySign);
        show("电池电流",HardwareStats.current(ua));
        show("电池电压",HardwareStats.voltage(batteryMv));
        show("估计功率",HardwareStats.power(ua,batteryMv));
    }
    private void battery(Intent i){
        int status=i==null?-1:i.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
        if(status>=0)batteryStatus=status;
        int sign=HardwareStats.convention(batterySign,batteryUa,status);
        if(sign!=batterySign){batterySign=sign;if(page==4)showPower();}
        if(page==4){batteryMv=i==null?-1:i.getIntExtra(BatteryManager.EXTRA_VOLTAGE,-1);showPower();}
        int l=i==null?-1:i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
        int scale=i==null?0:i.getIntExtra(BatteryManager.EXTRA_SCALE,0);
        level=l>=0 && l<=scale && scale>0?(int)Math.round(100d*l/scale):-1;
        meter("剩余电量",level,100);
        temp=i==null?Integer.MIN_VALUE:i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Integer.MIN_VALUE);
        show("电池温度",temp==Integer.MIN_VALUE?Live.NA:String.format(Locale.US,"%.1f °C",temp/10d));
        String[] states={Live.NA,Live.NA,"充电中","放电中","未充电","已充满"};
        show("充电状态",status>=0 && status<states.length?states[status]:Live.NA);dialogue();
    }
    private void refreshHome(){if(sampler!=null)tick();}
    private void tick(){
        // Sample both clocks together, without a Binder call or UI work in between.
        long uptime=android.os.SystemClock.uptimeMillis();
        long elapsed=android.os.SystemClock.elapsedRealtime();
        show("运行时间",HardwareStats.duration(elapsed));
        if(page==4){
            show("开机清醒累计",HardwareStats.duration(uptime));
            show("开机深睡累计",HardwareStats.sleep(elapsed,uptime));
            show("深睡占比",HardwareStats.sleepRatio(elapsed,uptime));
        }
        if(page==1 && look.pane.clock!=PaneStyle.HIDDEN)show("clock",clockTime());
        ActivityManager.MemoryInfo ram=new ActivityManager.MemoryInfo();
        try{getSystemService(ActivityManager.class).getMemoryInfo(ram);meter("运行内存",ram.totalMem-ram.availMem,ram.totalMem);}
        catch(RuntimeException e){meter("运行内存",-1,0);ram.totalMem=0;}
        if(page==4){
            boolean valid=ram.totalMem>0;
            show("RAM 总量",valid?HardwareStats.memory(ram.totalMem):Live.NA);
            show("可用内存",valid && ram.availMem<=ram.totalMem?HardwareStats.memory(ram.availMem):Live.NA);
            show("低内存阈值",valid?HardwareStats.memory(ram.threshold):Live.NA);
        }
        heat=-1;
        if(Build.VERSION.SDK_INT>=29)try{heat=getSystemService(PowerManager.class).getCurrentThermalStatus();}catch(RuntimeException ignored){}
        String[] names={"正常","轻微","中等","严重","危急","紧急","关机"};
        if(heat>=names.length)heat=-1;
        show("系统热状态",heat<0?Live.NA:names[heat]);dialogue();
    }
    private final Runnable pulse=new Runnable(){public void run(){
        if(sampler==null)return;
        tick();ui.postDelayed(this,2000);
    }};
    // Cache only within this foreground interval. Never queue command waits on the CPU sampler.
    private BootStatus boot;
    private ScheduledExecutorService detailIO;
    private void showBoot(BootStatus state){
        show("Bootloader",state.loader);show("Verified Boot",state.verified);
        showPolicy();show("su 文件",state.su);
    }
    private static String shizukuStatus(){
        Boolean binder=null,granted=null;
        try{
            binder=rikka.shizuku.Shizuku.pingBinder();
            if(binder){
                int result=rikka.shizuku.Shizuku.checkSelfPermission();
                if(result==android.content.pm.PackageManager.PERMISSION_GRANTED)granted=true;
                else if(result==android.content.pm.PackageManager.PERMISSION_DENIED)granted=false;
            }
        }catch(RuntimeException ignored){ /* Preserve a successful ping if permission is unavailable. */ }
        return BootStatus.shizuku(binder,granted);
    }
    private void startDetails(ScheduledExecutorService session){
        show("Root 会话",BootStatus.rootSession(sources.effective()));
        show("Shizuku",BootStatus.UNKNOWN);
        detailIO=Executors.newScheduledThreadPool(2);
        clearTrend();
        showVulkan(VulkanStats.declared(0));
        detailIO.execute(()->{
            VulkanStats fallback=VulkanProbe.declared(getPackageManager());
            deliver(session,()->showVulkan(fallback));
            VulkanStats physical=VulkanProbe.query();
            if(physical!=null)deliver(session,()->showVulkan(physical));
        });
        for(String key:new String[]{"GPU 厂商","渲染器","OpenGL ES","传感器","核列表","最高频率分组","当前最高频率"})show(key,"读取中…");
        detailIO.execute(()->readSensors(session));
        detailIO.execute(()->{
            GpuInfo gpu=GpuInfo.read();
            deliver(session,()->{graphics.gl=gpu;graphics.refresh();show("GPU 厂商",gpu.vendor);show("渲染器",gpu.renderer);show("OpenGL ES",gpu.version);});
        });
        session.scheduleWithFixedDelay(()->{
            long raw=Long.MIN_VALUE;
            try{raw=getSystemService(BatteryManager.class).getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);}
            catch(RuntimeException ignored){}
            final long ua=raw;
            deliver(session,()->{batteryUa=ua;batterySign=HardwareStats.convention(batterySign,ua,batteryStatus);showPower();});
        },0,2,TimeUnit.SECONDS);
        if(boot!=null)showBoot(boot);
        else{
            showPolicy();
            for(String key:new String[]{"Bootloader","Verified Boot","su 文件"})show(key,"读取中…");
            detailIO.execute(()->{
                BootStatus state=BootReader.read();
                deliver(session,()->{boot=state;showBoot(state);});
            });
        }
        detailIO.scheduleWithFixedDelay(()->{
            String status=shizukuStatus();
            deliver(session,()->show("Shizuku",status));
        },0,3,TimeUnit.SECONDS);
    }
    private void startLiveUpdates(){
        if(!resumed || (page!=1 && page!=4) || sampler!=null)return;
        ScheduledExecutorService session=sampler=Executors.newSingleThreadScheduledExecutor();
        if(page==4){startDetails(session);cell=new CellWatch(this,s->{if(session==sampler)show("蜂窝信号",s);});}
        Readings process=new Readings();show("本应用 CPU","采样中…");
        session.scheduleWithFixedDelay(()->{
            String value=process.sample(android.os.SystemClock.uptimeMillis(),android.os.Process.getElapsedCpuTime());
            deliver(session,()->show("本应用 CPU",value));
        },0,2,TimeUnit.SECONDS);
        batteryReceiver=new BroadcastReceiver(){public void onReceive(Context c,Intent i){
            if(sampler==session)battery(i);
        }};
        Intent sticky=null;
        try{sticky=registerReceiver(batteryReceiver,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));}
        catch(SecurityException e){batteryReceiver=null;}
        battery(sticky);pulse.run();
        show("CPU 使用率","采样中…");show("CPU0 频率",Live.NA);
        session.scheduleWithFixedDelay(new Runnable(){
            private Metrics stats=new Metrics();
            private int last=-1;
            private Object origin;
            public void run(){
                try{
                    Sources.Frame frame=sources.read();
                    long sampledAt=android.os.SystemClock.elapsedRealtime();
                    if(frame==null){deliver(session,()->addTrend(sampledAt,-1));return;}
                    if(last!=frame.source||origin!=frame.origin){stats=new Metrics();last=frame.source;origin=frame.origin;}
                    Metrics.Sample result=stats.parse(frame.text);
                    // Keep the app-side fallback for missing fields in a fixed Root frame.
                    if(frame.source==2 && (Live.NA.equals(result.value("GPU 频率")) || Live.NA.equals(result.value("GPU 负载"))))
                        LocalProbe.supplementGpu(result);
                    deliver(session,()->{
                        if(!sources.accepts(frame)){addTrend(sampledAt,-1);return;}
                        if(page==4){
                            if(displayedFrame==null || displayedFrame.source!=frame.source || displayedFrame.origin!=frame.origin)clearTrend();
                            addTrend(sampledAt,result.peakCurrentKhz);
                        }
                        displayedFrame=frame;
                        for(java.util.Map.Entry<String,String> e:result.fields.entrySet())show(e.getKey(),e.getValue());
                        show("核列表",result.cores.isEmpty()?"未提供逐核数据":android.text.TextUtils.join("\n\n",result.cores));
                        show("采样来源",sources.status());
                    });
                }catch(RuntimeException e){
                    long failedAt=android.os.SystemClock.elapsedRealtime();
                    deliver(session,()->{
                        show("CPU 使用率","读取失败");
                        if(page==4){
                            addTrend(failedAt,-1);
                            for(String key:new String[]{"CPU0 频率","当前最高频率","最高频率分组","核列表","GPU 频率","GPU 负载"})show(key,Live.NA);
                        }
                    });
                }
            }
        },0,2,TimeUnit.SECONDS);
        session.scheduleWithFixedDelay(()->{
            try{
                android.os.StatFs disk=new android.os.StatFs(getFilesDir().getPath());
                long total=disk.getTotalBytes(),free=disk.getAvailableBytes();
                deliver(session,()->{meter("数据分区",total-free,total);show("可用空间",String.format(Locale.US,"%.1f GiB",free/1073741824d));});
            }catch(RuntimeException e){deliver(session,()->{meter("数据分区",-1,0);show("可用空间",Live.NA);});}
        },0,30,TimeUnit.SECONDS);
    }
    private synchronized void deliver(ScheduledExecutorService session,Runnable task){
        if(!session.isShutdown())ui.post(()->{if(sampler==session)task.run();});
    }
    private CellWatch cell;
    private synchronized void stopLiveUpdates(){
        graphics.clear();
        if(sensorDialog!=null){sensorDialog.dismiss();sensorDialog=null;}
        sensorDetails=null;batteryUa=Long.MIN_VALUE;batteryMv=-1;batteryStatus=-1;batterySign=1;
        clearTrend();
        if(cell!=null){cell.close();cell=null;show("蜂窝信号",Live.NA);}
        if(sampler!=null){sampler.shutdownNow();sampler=null;}
        if(detailIO!=null){detailIO.shutdownNow();detailIO=null;}
        ui.removeCallbacksAndMessages(null);
        if(batteryReceiver!=null){unregisterReceiver(batteryReceiver);batteryReceiver=null;}
    }
    void managePortraits(){workshop.manage(null);}
    void portraitChanged(){portraitUri=ThemeArt.uri(getPreferences(0).getString("portrait",null));build();}
    void portraitThumb(ImageView v){workshop.images.load(look.portrait(),180,b->{if(b!=null)v.setImageBitmap(b);});}
    void choosePortrait() { Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("image/*"); i.addCategory(Intent.CATEGORY_OPENABLE); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);try{startActivityForResult(i, PICK_IMAGE);}catch(RuntimeException ex){Toast.makeText(this,"未找到图片选择器",Toast.LENGTH_SHORT).show();} }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(workshop.picked(request,result,data))return;
        if(request!=PICK_IMAGE || result!=RESULT_OK || data==null || data.getData()==null)return;
        Uri next=data.getData();
        workshop.images.load(next,960,image->{
            if(isFinishing()||isDestroyed())return;
            if(image==null||!Portraits.local(next.toString())){Toast.makeText(this,"图片不可读，未收藏",Toast.LENGTH_SHORT).show();return;}
            try{getContentResolver().takePersistableUriPermission(next,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            catch(RuntimeException e){Toast.makeText(this,"请从本机文件中选择可长期读取的图片",Toast.LENGTH_SHORT).show();return;}
            java.util.Set<String> items=Portraits.library(getPreferences(0).getAll());items.add(next.toString());
            getPreferences(0).edit().putStringSet(Portraits.LIB,items).apply();
            if(resumed)managePortraits();
        });
    }
}
