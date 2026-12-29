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
    private final int[] accents = {Color.rgb(136, 71, 95), Color.rgb(55, 102, 145), Color.rgb(111, 76, 145), Color.rgb(58, 111, 87)};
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
    }
    void redrawSettings(){
        int y=scroller==null?0:scroller.getScrollY();build();
        ScrollView target=scroller;target.post(()->target.scrollTo(0,y));
    }
    void setLook(boolean theme,int n){
        if(theme)themeIndex=n;else mode=n;
        getPreferences(0).edit().putInt(theme?"theme":"appearance",n).apply();redrawSettings();
    }
    void clearPortrait(){
        Uri old=portraitUri;portraitUri=null;getPreferences(0).edit().remove("portrait").apply();
        if(old!=null)try{getContentResolver().releasePersistableUriPermission(old,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}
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
        themeIndex = getPreferences(0).getInt("theme", 0);
        android.content.SharedPreferences prefs=getPreferences(0);
        mode=prefs.getInt("appearance",prefs.contains("dark")?(prefs.getBoolean("dark",false)?2:1):0);
        String saved = getPreferences(0).getString("portrait", null);
        if (saved != null) portraitUri = Uri.parse(saved);
        page = state == null ? 1 : state.getInt("page",1);
        build();
    }

    @Override protected void onResume() { super.onResume(); resumed=true; sources.foreground(); startLiveUpdates(); }
    @Override protected void onPause() { resumed=false; stopLiveUpdates(); super.onPause(); }
    @Override protected void onStop(){sources.leave();super.onStop();}
    @Override protected void onDestroy() { sources.leave();stopLiveUpdates(); ui.removeCallbacksAndMessages(null); super.onDestroy(); }

    private int dp(int n) { return (int) (n * getResources().getDisplayMetrics().density + .5f); }
    private int accent() { return dark?ColorUtils.blendARGB(accents[themeIndex],Color.WHITE,.58f):accents[themeIndex]; }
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
        card.setCardBackgroundColor(surface()); card.setRadius(dp(24)); card.setCardElevation(0); card.setStrokeWidth(0);
        return card;
    }

    private int page = 1;
    private int surface() { return dark ? ColorUtils.blendARGB(0xff17171a, accents[themeIndex], .08f) : Color.WHITE; }
    private int tint(float amount) { return dark ? ColorUtils.blendARGB(0xff17171a, accents[themeIndex], amount) : ColorUtils.blendARGB(Color.WHITE, accent(), amount); }
    private int ink() { return dark ? ColorUtils.blendARGB(Color.WHITE, accent(), .08f) : ColorUtils.blendARGB(0xff17171a, accents[themeIndex], .24f); }
    private int muted() { return dark ? 0xffc8c1c5 : 0xff7d6971; }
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
        dark=mode==2 || (mode==0 && (getResources().getConfiguration().uiMode & 48)==32);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if(page<1 || page>=tabs.length) page=1;
        if(screen==null) createShell();
        rememberScroll();
        interruptMotion();
        tabHost.removeAllViews();
        java.util.Arrays.fill(tabs,null);
        scroller=null;
        screen.setBackgroundColor(tint(.075f));
        nav.palette(surface(),accent(),ink(),dark);
        tabHost.setBackgroundColor(tint(.075f));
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
        String[] titles = {"", "NagisaFetch for Android", "主题", "设置", "详情"};
        header.addView(label(titles[page],27,ink()),new LinearLayout.LayoutParams(0,-2,1));
        if(page==1) header.addView(button("刷新",this::refreshHome));
        body.addView(header);
        if(page==1) home(body);
        if(page==2) {
            String[] names={"樱花粉  ·  Nagisa","冰川蓝  ·  Nord","藤花紫  ·  Iris","抹茶绿  ·  Matcha"};
            for(int i=0;i<names.length;i++) {
                final int n=i;
                MaterialButton option=button(names[i]+(i==themeIndex?"    ✓":""),()->{
                    themeIndex=n; getPreferences(0).edit().putInt("theme",n).apply(); build();
                });
                option.setBackgroundTintList(ColorStateList.valueOf(ColorUtils.blendARGB(Color.WHITE,accents[i],.15f)));
                option.setTextColor(accents[i]); option.setStrokeColor(ColorStateList.valueOf(accents[i]));
                option.setStrokeWidth(i==themeIndex?dp(2):0); option.setMinimumHeight(dp(66));body.addView(option);
            }
        }
        if(page==3){
            settings=new SettingsPanel(this,sources,dark,ink(),accent(),surface());
            settings.render(body,mode,themeIndex,portraitUri,nickname());
        }
        if(page==4) details(body);
    }
    private String nickname(){
        String name=getPreferences(0).getString("nickname", "");return name.isEmpty()?Build.MODEL:name;
    }
    private void home(LinearLayout body) {
        MaterialCardView hero=card(); body.addView(hero);
        LinearLayout row=new LinearLayout(this); row.setPadding(dp(12),dp(12),dp(12),dp(12));hero.addView(row);
        FrameLayout art=new FrameLayout(this);art.setMinimumHeight(dp(242));art.setBackground(fill(tint(.36f),18));art.setClipToOutline(true);
        ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if(portraitUri!=null) try{image.setImageURI(portraitUri);}catch(RuntimeException ignored){}
        art.addView(image,new FrameLayout.LayoutParams(-1,-1));
        View shade=new View(this);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0,0x22000000,0x99000000}));art.addView(shade);
        if(image.getDrawable()==null){TextView add=label("＋  添加立绘",14,ink());add.setGravity(Gravity.CENTER);art.addView(add,new FrameLayout.LayoutParams(-1,dp(64)));}
        TextView clock=label("",42,Color.WHITE); values.put("clock",clock);clock.setTextSize(42);clock.setTextColor(Color.WHITE);clock.setLineSpacing(0,.91f);clock.setGravity(Gravity.CENTER);clock.setPadding(0,0,0,dp(16));clock.setShadowLayer(8,0,2,0x66000000);
        art.addView(clock,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));art.setContentDescription("更换立绘");art.setOnClickListener(v->choosePortrait());
        row.addView(art,new LinearLayout.LayoutParams(0,-1, .44f));
        LinearLayout details=column(0);details.setPadding(dp(16),0,dp(2),0);details.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(details,new LinearLayout.LayoutParams(0,-2,.56f));
        long minutes=android.os.SystemClock.elapsedRealtime()/60000;
        String[][] fields={{"设备名称",nickname()},{"操作系统","Android "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT},{"处理器架构",Build.SUPPORTED_ABIS[0]},{"开机时长",minutes/60+" 小时 "+minutes%60+" 分"}};
        for(String[] field:fields){ TextView key=label(field[0],12,accent());key.setPadding(0,dp(9),0,0);details.addView(key);TextView value=label(field[1],16,ink()); details.addView(value); if(field[0].equals("开机时长")) values.put("运行时间",value); }
        body.addView(sectionTitle("硬件状态",accent()));
        MaterialCardView status=card();LinearLayout metrics=column(18);status.addView(metrics);body.addView(status);
        usage(metrics,"运行内存"); usage(metrics,"数据分区"); usage(metrics,"剩余电量");
        TextView quote=label("",16,ink()); quote.setVisibility(View.GONE); values.put("quote",quote);metrics.addView(quote);
        body.addView(infoCard(new String[][]{{"充电状态",Live.NA},{"电池温度",Live.NA},{"系统热状态",Live.NA},{"CPU 使用率",Live.NA},{"CPU0 频率",Live.NA},{"采样来源",sources.status()}}));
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
                {"运行时间",Live.NA},{"运行内存",Live.NA},
                {"CPU 使用率",Live.NA},{"CPU0 频率",Live.NA},
                {"传感器", String.valueOf(((SensorManager)getSystemService(Context.SENSOR_SERVICE)).getSensorList(Sensor.TYPE_ALL).size()) + " 个"}
        }));
        body.addView(sectionTitle("处理器与图形",accent()));
        body.addView(infoCard(new String[][]{{"采样来源",sources.status()},{"GPU 频率",Live.NA},{"GPU 负载",Live.NA}}));
        body.addView(sectionTitle("各核心 · 负载与频率",accent()));
        MaterialCardView cores=card();TextView lines=label("采样中…",14,ink());lines.setPadding(dp(16),dp(16),dp(16),dp(16));
        lines.setLineSpacing(dp(3),1);values.put("核列表",lines);cores.addView(lines);body.addView(cores);
        body.addView(sectionTitle("热区 · 同类最高读数",accent()));
        body.addView(infoCard(new String[][]{{"CPU 热区",Live.NA},{"GPU 热区",Live.NA},{"SoC 热区",Live.NA}}));
        body.addView(sectionTitle("电池与温度", accent()));
        body.addView(infoCard(new String[][]{{"剩余电量",Live.NA},{"电池温度",Live.NA},{"充电状态",Live.NA},{"系统热状态",Live.NA},{"循环次数",Live.NA},{"满充容量",Live.NA},{"设计容量",Live.NA}}));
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
        TextView reading=label(Live.NA,13,accent()); row.addView(reading); box.addView(row);
        values.put(title,reading);
        LinearProgressIndicator track=new LinearProgressIndicator(this);track.setTrackThickness(dp(7));track.setTrackCornerRadius(dp(4));track.setIndicatorColor(accent());track.setTrackColor(tint(.13f));bars.put(title,track);track.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,dp(7));size.setMargins(0,dp(6),0,title.equals("剩余电量")?dp(3):dp(16));box.addView(track,size);
    }
    private TextView sectionTitle(String title, int color) { TextView t = label("✦ " + title, 16, color); t.setTypeface(null, 1); t.setPadding(0, dp(20), 0, dp(8)); return t; }
    private MaterialCardView infoCard(String[][] rows) {
        MaterialCardView card = card(); LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(16), dp(8), dp(16), dp(8));
        for (String[] row : rows) { LinearLayout line = new LinearLayout(this); line.setGravity(Gravity.CENTER_VERTICAL); line.setMinimumHeight(dp(42)); line.addView(label(row[0], 14, accent()), new LinearLayout.LayoutParams(0, -2, 1)); TextView value = label(row[1], 14, ink()); values.put(row[0],value); value.setGravity(Gravity.END); line.addView(value, new LinearLayout.LayoutParams(0, -2, 2)); box.addView(line); }
        card.addView(box); return card;
    }
    private String resolution() { android.util.DisplayMetrics m = getResources().getDisplayMetrics(); return m.widthPixels + " × " + m.heightPixels + " px"; }
    private void show(String key,String text){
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
    private void battery(Intent i){
        int l=i==null?-1:i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
        int scale=i==null?0:i.getIntExtra(BatteryManager.EXTRA_SCALE,0);
        level=l>=0 && l<=scale && scale>0?(int)Math.round(100d*l/scale):-1;
        meter("剩余电量",level,100);
        temp=i==null?Integer.MIN_VALUE:i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Integer.MIN_VALUE);
        show("电池温度",temp==Integer.MIN_VALUE?Live.NA:String.format(Locale.US,"%.1f °C",temp/10d));
        int status=i==null?-1:i.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
        String[] states={Live.NA,Live.NA,"充电中","放电中","未充电","已充满"};
        show("充电状态",status>=0 && status<states.length?states[status]:Live.NA);dialogue();
    }
    private void refreshHome(){if(sampler!=null)tick();}
    private void tick(){
        long seconds=android.os.SystemClock.elapsedRealtime()/1000;
        show("运行时间",String.format(Locale.US,"%d 小时 %02d 分 %02d 秒",seconds/3600,seconds/60%60,seconds%60));
        if(page==1)show("clock",android.text.format.DateFormat.format(android.text.format.DateFormat.is24HourFormat(this)?"HH\nmm":"hh\nmm",System.currentTimeMillis()).toString());
        ActivityManager.MemoryInfo ram=new ActivityManager.MemoryInfo();
        try{getSystemService(ActivityManager.class).getMemoryInfo(ram);meter("运行内存",ram.totalMem-ram.availMem,ram.totalMem);}
        catch(RuntimeException e){meter("运行内存",-1,0);}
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
    private void startLiveUpdates(){
        if(!resumed || (page!=1 && page!=4) || sampler!=null)return;
        ScheduledExecutorService session=sampler=Executors.newSingleThreadScheduledExecutor();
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
            public void run(){
                try{
                    Sources.Frame frame=sources.read();if(frame==null)return;
                    if(last!=frame.source){stats=new Metrics();last=frame.source;}
                    Metrics.Sample result=stats.parse(frame.text);
                    deliver(session,()->{
                        if(frame.source!=sources.effective())return;
                        for(java.util.Map.Entry<String,String> e:result.fields.entrySet())show(e.getKey(),e.getValue());
                        show("核列表",result.cores.isEmpty()?"未提供逐核数据":android.text.TextUtils.join("\n\n",result.cores));
                        show("采样来源",sources.status());
                    });
                }catch(RuntimeException e){deliver(session,()->show("CPU 使用率","读取失败"));}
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
    private synchronized void stopLiveUpdates(){
        if(sampler!=null){sampler.shutdownNow();sampler=null;}
        ui.removeCallbacksAndMessages(null);
        if(batteryReceiver!=null){unregisterReceiver(batteryReceiver);batteryReceiver=null;}
    }
    void choosePortrait() { Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("image/*"); i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i, PICK_IMAGE); }
    @Override protected void onActivityResult(int request, int result, Intent data) { super.onActivityResult(request, result, data); if (request == PICK_IMAGE && result == RESULT_OK && data != null && data.getData() != null) { portraitUri = data.getData(); try { getContentResolver().takePersistableUriPermission(portraitUri, data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {} getPreferences(0).edit().putString("portrait", portraitUri.toString()).apply(); if(page==3)redrawSettings();else build(); } }
}
