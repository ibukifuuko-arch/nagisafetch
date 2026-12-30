package cool.ibukifuuko.nagisafetch;

import android.app.Dialog;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.slider.Slider;
import java.util.*;

/** Private artwork is deliberately separate from the built-in palette definitions. */
final class ThemeWorkshop {
    static final int PICK_WALL=711,PICK_ART=712;
    final MainActivity a;
    final SharedPreferences prefs;
    final ThemeArt images;
    private boolean starsOnly,closed,picking,decoding;
    private Dialog dialog;
    private Draft draft;
    private LinearLayout gallery;
    private Button allButton,starButton;
    private boolean night;
    private int selected;
    private Uri shared;
    private ThemeBook current;
    static final class Draft {
        final int index;
        final ThemeBook style;
        Uri photo,wall;
        final Uri common;
        Composition artFocus,wallFocus;
        ThemeArt.Portrait portraitView;
        FrameEditor editor;
        final boolean locked;
        final Uri pinned;
        final Composition pinnedFrame;
        Brand brand;
        IdentityStyle mark;
        Uri logo;
        Uri portrait(){return IdentityStyle.portrait(locked,pinned,photo,common);}
        Composition focus(){return IdentityStyle.focus(locked,pinnedFrame,artFocus);}
        void replace(boolean background,Uri next){
            if(background){wall=next;wallFocus=Composition.CENTER;}
            else if(!locked){photo=next;artFocus=Composition.CENTER;}
        }
        int strength;
        PaneStyle pane;
        PanelLayer layer;
        Draft(int index,ThemeBook style,SharedPreferences p){
            this.index=index;this.style=style;
            photo=ThemeArt.uri(p.getString(style.key("portrait"),null));
            wall=ThemeArt.uri(p.getString(style.key("wall"),null));
            strength=PaneStyle.limit(p.getInt(style.key("strength"),80),0,100);
            pane=PaneStyle.decode(p.getString(style.key("pane.v1"),null));
            // Reuse the original grant and epoch in place, including on downgrade.
            common=ThemeArt.uri(p.getString("portrait",null));
            locked=p.getBoolean(IdentityStyle.LOCK,false);
            pinned=ThemeArt.uri(p.getString(IdentityStyle.URI,null));
            pinnedFrame=Composition.decode(p.getString(IdentityStyle.FRAME,null));
            mark=new IdentityStyle(p.getInt(style.key("mark.mode"),0),p.getInt(style.key("mark.align"),0),p.getString(style.key("mark.text"),""));
            logo=ThemeArt.uri(p.getString(style.key("mark.uri"),null));
            wallFocus=wall==null?Composition.CENTER:Composition.decode(p.getString(style.key("wall.frame.v1"),null));
            artFocus=(photo==null&&common==null)||photo==null&&p.getLong(style.key("commonEpoch"),0)!=p.getLong("portraitEpoch",0)
                    ?Composition.CENTER:Composition.decode(p.getString(style.key("portrait.frame.v1"),null));
        }
        void reset(){if(!locked)replace(false,null);replace(true,null);strength=80;pane=new PaneStyle();mark=new IdentityStyle();logo=null;}
    }
    private final ThemeShelf shelf;
    private final ThemeDocuments documents;
    ThemeWorkshop(MainActivity a){
        this.a=a;prefs=a.getPreferences(0);images=new ThemeArt(a);
        shelf=new ThemeShelf(prefs.getAll());documents=new ThemeDocuments(a,this::previewImport);
        if(!prefs.contains(Portraits.LIB))prefs.edit().putStringSet(Portraits.LIB,Portraits.library(prefs.getAll())).apply();
    }
    private Dialog library,detail;
    private com.google.android.material.dialog.MaterialAlertDialogBuilder sheet(String title){
        return new com.google.android.material.dialog.MaterialAlertDialogBuilder(new android.view.ContextThemeWrapper(a,night?R.style.NightPanel:R.style.DayPanel)).setTitle(title);
    }
    private void dismissLibrary(){if(detail!=null)detail.dismiss();if(library!=null)library.dismiss();detail=library=null;}
    void manage(Draft edit){
        if(closed||a.isFinishing()||a.isDestroyed()||edit!=draft)return;
        dismissLibrary();night=a.themeDark();Draft active=edit==null?applied(saved()):edit;
        ThemeBook t=active.style;LinearLayout list=box(true);list.setPadding(dp(20),0,dp(20),0);
        ScrollView scroll=new ScrollView(a);scroll.addView(list);
        library=sheet("立绘管理器").setView(scroll).setNegativeButton("返回",null).create();
        list.addView(text(t.title+" · "+(active.locked?"已锁定，仅预览":edit!=null?"仅修改草稿，应用后保存":active.photo!=null?"专属优先，切换仅影响本主题":"使用通用立绘"),14,t.ink(night)));
        if(active.locked&&edit==null)list.addView(action("解锁并恢复跟随主题",t,false,()->{dismissLibrary();lock(false);manage(null);}));
        if(!active.locked&&edit==null&&active.photo!=null)list.addView(action("取消本主题专属，改用通用",t,false,()->select(active,null,false,false)));
        list.addView(action(edit==null?"＋ 添加本地收藏":"从文件选择到草稿",t,true,()->{dismissLibrary();if(edit==null)a.choosePortrait();else pick(PICK_ART);}));
        Set<String> locals=Portraits.library(prefs.getAll());Uri currentArt=active.portrait();
        if(currentArt==null)list.addView(text("✓ 当前 · 默认团子",14,t.ink(night)));
        else if(!Portraits.builtin(currentArt.toString())&&!locals.contains(currentArt.toString()))entry(list,active,edit!=null,currentArt,"使用中 · 未收藏",false);
        list.addView(text("CLANNAD  ·  看板娘",18,t.color(night,0)));
        Set<String> bundled=new HashSet<>();
        try{String[] files=a.getAssets().list("clannad");if(files!=null)Collections.addAll(bundled,files);}catch(java.io.IOException ignored){}
        for(int slot=0;slot<Portraits.CAST.length;slot++){
            final int n=slot;
            String name=Portraits.NAMES[n];
            Uri custom=ThemeArt.uri(prefs.getString(Portraits.key(n),null));
            boolean packed=bundled.contains(Portraits.CAST[n]+".png");
            Uri portrait=custom!=null?custom:packed?Uri.parse(Portraits.id(n)):null;
            if(portrait!=null)entry(list,active,edit!=null,portrait,name,false);
            if(edit==null){
                String caption=portrait==null?name+"  ·  选择立绘":"管理「"+name+"」";
                list.addView(action(caption,t,false,()->cast(n,custom,locals,t)));
            }else if(portrait==null)list.addView(text(name+"  ·  请先在首页管理器配图",13,t.ink(night)));
        }
        list.addView(text("我的收藏  ·  自由导入",16,t.color(night,0)));
        int i=0;for(String path:locals)entry(list,active,edit!=null,Uri.parse(path),"本地收藏 "+(++i),true);
        if(Portraits.SCARF.equals(String.valueOf(currentArt))||Portraits.TIDE.equals(String.valueOf(currentArt)))
            entry(list,active,edit!=null,currentArt,"旧版示例",false);
        library.show();
    }
    private static final int PICK_CAST=730;
    private void cast(int slot,Uri prior,Set<String> locals,ThemeBook style){
        String name=Portraits.NAMES[slot];
        LinearLayout choices=box(true);choices.setPadding(dp(16),0,dp(16),dp(8));
        ScrollView scroll=new ScrollView(a);scroll.addView(choices);
        choices.addView(text("给这个角色配图，再点缩略图应用。不会自动替换已用立绘。",14,style.ink(night)));
        choices.addView(action("从文件选择",style,true,()->{
            dismissLibrary();
            Intent it=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try{a.startActivityForResult(it,PICK_CAST+slot);}catch(RuntimeException ex){toast("无法打开图片选择器");manage(null);}
        }));
        if(prior!=null)choices.addView(action("解除配图 · 保留原文件",style,false,()->saveCast(slot,null)));
        int i=0;
        for(String path:locals){
            Uri u=Uri.parse(path);LinearLayout r=box(false);choices.addView(r);
            ImageView thumb=new ImageView(a);r.addView(thumb,dp(52),dp(72));
            MaterialButton pick=action("使用收藏 "+(++i),style,false,()->saveCast(slot,u));pick.setEnabled(false);r.addView(pick,flex());
            images.load(u,180,b->{if(b!=null){thumb.setImageBitmap(b);pick.setEnabled(true);}else pick.setText("图片不可用");});
        }
        detail=sheet(name+" · 配图").setView(scroll).setNegativeButton("取消",null).show();
    }
    private void saveCast(int slot,Uri next){
        String key=Portraits.key(slot);Uri prior=ThemeArt.uri(prefs.getString(key,null));
        prefs.edit().putString(key,next==null?null:next.toString()).apply();
        releaseUnused(prior);manage(null);
    }
    private void entry(LinearLayout list,Draft d,boolean preview,Uri u,String name,boolean removable){
        LinearLayout row=box(false);row.setPadding(0,dp(6),0,dp(6));list.addView(row);
        ImageView thumb=new ImageView(a);row.addView(thumb,dp(58),dp(88));
        String title=(u.equals(d.portrait())?"✓ 当前 · ":"")+name;
        Runnable open=()->{
            ImageView large=new ImageView(a);large.setAdjustViewBounds(true);large.setMaxHeight(dp(305));
            LinearLayout panel=box(true);panel.setPadding(dp(18),0,dp(18),0);panel.addView(large,-1,-2);
            ScrollView scroll=new ScrollView(a);scroll.addView(panel);
            Dialog win=sheet(title).setView(scroll).setNegativeButton("返回",null).create();detail=win;win.show();
            images.load(u,960,b->{
                if(closed||!win.isShowing())return;
                if(b==null){panel.addView(text("图片不可用",14,d.style.ink(night)));return;}
                large.setImageBitmap(b);
                if(!d.locked){
                    panel.addView(action(preview?"选择到主题草稿":"设为本主题专属",d.style,true,()->select(d,u,false,preview)));
                    if(!preview&&d.photo==null)panel.addView(action("设为通用 · 影响所有跟随主题",d.style,false,()->select(d,u,true,false)));
                }
            });
        };
        thumb.setOnClickListener(v->open.run());row.addView(action(title,d.style,false,open),flex());
        images.load(u,180,b->{if(b!=null)thumb.setImageBitmap(b);else thumb.setImageResource(R.drawable.nf_remove);});
        if(removable&&!preview)row.addView(action("移除",d.style,false,()->detail=sheet("移除收藏？").setMessage("不会删除原文件，也不会清除正在使用的立绘。").setNegativeButton("取消",null).setPositiveButton("移除",(w,k)->{
            Set<String> items=Portraits.library(prefs.getAll());items.remove(u.toString());prefs.edit().putStringSet(Portraits.LIB,items).apply();releaseUnused(u);manage(null);
        }).show()));
    }
    private void select(Draft d,Uri u,boolean common,boolean preview){
        Draft real=applied(d.index);
        if(closed||d.locked||!Portraits.writable(real.locked,common,real.photo!=null))return;
        dismissLibrary();
        if(!common){
            if(preview&&d!=draft)return;
            if(u!=null&&u.equals(d.portrait()))d.photo=u;else d.replace(false,u);
            if(preview){present();return;}
            prefs.edit().putString(d.style.key("portrait"),u==null?null:u.toString())
                .putString(d.style.key("portrait.frame.v1"),d.artFocus.encode())
                .putLong(d.style.key("commonEpoch"),prefs.getLong("portraitEpoch",0)).apply();
            releaseUnused(real.photo);a.portraitChanged();return;
        }
        if(!u.equals(real.common)){
            prefs.edit().putString("portrait",u.toString()).putLong("portraitEpoch",prefs.getLong("portraitEpoch",0)+1).apply();releaseUnused(real.common);
            a.portraitChanged();
        }
    }
    int saved(){return shelf.resolve(prefs.getString("themeId",null),prefs.getInt("theme",0));}
    Draft applied(int i){return new Draft(i,shelf.get(i),prefs);}
    static final int PICK_LOGO=713;
    void lock(boolean on){
        Draft active=applied(saved());if(on==active.locked)return;
        Uri u=active.portrait();
        prefs.edit().putBoolean(IdentityStyle.LOCK,on)
            .putString(IdentityStyle.URI,on&&u!=null?u.toString():null)
            .putString(IdentityStyle.FRAME,on?active.focus().encode():null).apply();
        if(!on)releaseUnused(active.pinned);
        a.redrawSettings();
    }
    private String pendingFrame;
    private boolean pendingWall;
    void close(){closed=true;dismissLibrary();if(draft!=null&&draft.editor!=null)draft.editor.dismiss();hide();images.close();}
    void save(Bundle out){
        documents.save(out);
        out.putBoolean("atelier.stars",starsOnly);
        if(draft==null)return;
        out.putString("atelier.edit",draft.style.id);out.putBoolean("atelier.pick",picking);
        out.putParcelable("atelier.photo",draft.photo);out.putParcelable("atelier.wall",draft.wall);
        out.putInt("atelier.amount",draft.strength);
        out.putParcelable("atelier.logo",draft.logo);
        out.putString("atelier.title",draft.mark.text);
        out.putInt("atelier.align",draft.mark.align);out.putInt("atelier.mode",draft.mark.mode);
        out.putString("atelier.pane",draft.pane.encode());
        out.putString("atelier.artFocus",draft.artFocus.encode());out.putString("atelier.wallFocus",draft.wallFocus.encode());
        if(draft.editor!=null){out.putString("atelier.frame",draft.editor.edit.value.encode());out.putBoolean("atelier.background",draft.editor.wall);}
    }
    void restore(Bundle state){
        if(state==null)return;
        documents.restore(state);
        starsOnly=state.getBoolean("atelier.stars");String id=state.getString("atelier.edit");if(id==null)return;
        int index=shelf.resolve(id,0);if(!id.equals(shelf.get(index).id))return;
        draft=applied(index);draft.photo=state.getParcelable("atelier.photo");
        draft.wall=state.getParcelable("atelier.wall");draft.strength=PaneStyle.limit(state.getInt("atelier.amount",80),0,100);
        if(state.containsKey("atelier.pane"))draft.pane=PaneStyle.decode(state.getString("atelier.pane"));
        draft.artFocus=Composition.decode(state.getString("atelier.artFocus"));draft.wallFocus=Composition.decode(state.getString("atelier.wallFocus"));
        pendingFrame=state.getString("atelier.frame");pendingWall=state.getBoolean("atelier.background");
        if(state.containsKey("atelier.mode")){
            draft.logo=state.getParcelable("atelier.logo");
            draft.mark=new IdentityStyle(state.getInt("atelier.mode"),state.getInt("atelier.align"),state.getString("atelier.title"));
        }
        picking=state.getBoolean("atelier.pick");
    }
    void resume(){if(!closed && draft!=null && !picking && !decoding && dialog==null)present();}
    private int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    private LinearLayout box(boolean vert){LinearLayout b=new LinearLayout(a);b.setOrientation(vert?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);if(!vert)b.setGravity(Gravity.CENTER_VERTICAL);return b;}
    private LinearLayout.LayoutParams flex(){return new LinearLayout.LayoutParams(0,-2,1);}
    private TextView text(String t,int size,int color){TextView v=new TextView(a);v.setText(t);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(true);v.setPadding(0,dp(2),0,dp(2));return v;}
    private MaterialButton action(String title,ThemeBook style,boolean solid,Runnable click){
        MaterialButton b=new MaterialButton(a);b.setText(title);b.setAllCaps(false);b.setTextSize(14);
        b.setPadding(dp(7),dp(8),dp(7),dp(8));b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));
        int accent=style.color(night,0);b.setTextColor(solid?(night?0xff101217:Color.WHITE):accent);
        b.setBackgroundTintList(ColorStateList.valueOf(solid?accent:ThemeBook.mix(style.surface(night),accent,.09f)));
        b.setElevation(0);b.setCornerRadius(dp(22));b.setOnClickListener(v->click.run());return b;
    }
    private void pair(LinearLayout host,View x,View y){LinearLayout r=box(false);r.addView(x,flex());LinearLayout.LayoutParams p=flex();p.setMarginStart(dp(8));r.addView(y,p);host.addView(r);}
    private boolean starred(ThemeBook t){return prefs.getBoolean(t.key("star"),false);}
    void render(LinearLayout host,int active,boolean dark,Uri portrait){
        selected=active;current=shelf.get(active);night=dark;shared=portrait;
        host.addView(action("导入 · .nftheme",current,false,()->{if(room())documents.choose(false);}),-1,-2);
        TextView heading=text("正在使用  ·  "+current.title+"  /  "+current.subtitle,15,current.ink(night));
        heading.setPadding(dp(4),0,dp(4),dp(12));host.addView(heading);
        allButton=action("全部",current,false,()->filter(false));starButton=action("收藏",current,false,()->filter(true));
        pair(host,allButton,starButton);gallery=box(true);host.addView(gallery);refreshGrid();
        MaterialButton defaults=action("恢复默认搭配",current,false,()->{draft=applied(0);draft.reset();present();});
        host.addView(defaults,new LinearLayout.LayoutParams(-1,-2));
        TextView tip=text("默认搭配为 Nagisa，锁定时保留立绘。只有点「应用」才会保存。",12,current.ink(night));tip.setPadding(dp(5),dp(6),dp(5),0);host.addView(tip);
    }
    private void filter(boolean stars){if(starsOnly==stars)return;starsOnly=stars;refreshGrid();}
    private void counts(){
        int total=0;for(int i=0;i<shelf.size();i++)if(starred(shelf.get(i)))total++;
        allButton.setText("全部  "+shelf.size());starButton.setText("收藏  "+total);
        for(Button button:new Button[]{allButton,starButton}){
            boolean on=(button==starButton)==starsOnly;button.setSelected(on);int c=current.color(night,0);
            button.setBackgroundTintList(ColorStateList.valueOf(on?c:ThemeBook.mix(current.surface(night),c,.10f)));
            button.setTextColor(on?(night?0xff101217:Color.WHITE):c);
        }
    }
    private void refreshGrid(){
        counts();gallery.removeAllViews();LinearLayout row=null;int n=0;
        android.content.res.Configuration cfg=a.getResources().getConfiguration();
        int columns=cfg.screenWidthDp<340||cfg.fontScale>1.2f?1:2;
        int local=shelf.size()-ThemeBook.ALL.length;
        for(int slot=0;slot<shelf.size();slot++){
            int i=slot<local?shelf.size()-1-slot:slot-local;
            ThemeBook t=shelf.get(i);if(starsOnly&&!starred(t))continue;
            if(n%columns==0){row=box(false);row.setGravity(Gravity.TOP);row.setPadding(0,dp(12),0,0);gallery.addView(row);}
            LinearLayout.LayoutParams p=flex();if(n%columns!=0)p.setMarginStart(dp(12));
            row.addView(tile(i),p);n++;
        }
        if(n==0){TextView empty=text("还没有收藏。去「全部」点一下星标吧。",15,current.ink(night));empty.setPadding(dp(8),dp(34),dp(8),dp(34));empty.setGravity(Gravity.CENTER);gallery.addView(empty);}
        else if(n%columns!=0){LinearLayout.LayoutParams p=flex();p.setMarginStart(dp(12));row.addView(new Space(a),p);}
        gallery.setPadding(0,0,0,dp(18));
    }
    private MaterialCardView tile(int index){
        Draft entry=applied(index);ThemeBook t=entry.style;boolean on=selected==index;
        MaterialCardView card=new MaterialCardView(a);card.setRadius(dp(22));card.setCardElevation(0);card.setCardBackgroundColor(t.surface(night));
        card.setStrokeWidth(on?dp(2):dp(1));card.setStrokeColor(on?current.color(night,0):ThemeBook.mix(t.surface(night),t.color(night,0),.18f));
        LinearLayout area=box(true);area.setPadding(dp(7),dp(7),dp(7),dp(6));card.addView(area);
        Mini preview=new Mini(entry,night,entry.portrait());preview.setContentDescription("预览 "+t.title+(on?"，当前使用":""));
        preview.setOnClickListener(v->open(index));preview.setFocusable(true);area.addView(preview,new LinearLayout.LayoutParams(-1,dp(144)));
        LinearLayout info=box(false);info.setPadding(dp(5),dp(3),0,0);LinearLayout lines=box(true);
        TextView name=text(t.title,15,t.ink(night));name.setTypeface(Typeface.create("sans-serif-medium",0));name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);
        lines.addView(name);lines.addView(text((on?"✓ ":"")+t.subtitle,12,t.color(night,0)));lines.setOnClickListener(v->open(index));info.addView(lines,flex());
        TextView star=text("",23,t.color(night,0));star.setGravity(Gravity.CENTER);star.setFocusable(true);star.setBackgroundResource(android.R.drawable.list_selector_background);
        starState(star,t);star.setOnClickListener(v->{prefs.edit().putBoolean(t.key("star"),!starred(t)).apply();starState(star,t);if(starsOnly)refreshGrid();else counts();});
        info.addView(star,new LinearLayout.LayoutParams(dp(48),dp(48)));area.addView(info);
        if(index>=ThemeBook.ALL.length)area.addView(action("删除",t,false,()->{
            detail=sheet("删除「"+t.title+"」？").setMessage((on?"将切换到 Nagisa。":"")+"仅删除此搭配，不删除原图。")
                .setNegativeButton("取消",null).setPositiveButton("删除",(w,k)->remove(entry)).show();
        }),-1,-2);
        return card;
    }
    private void remove(Draft entry){
        int index=entry.index;
        if(closed||index<ThemeBook.ALL.length||index>=shelf.size()||shelf.get(index)!=entry.style)return;
        SharedPreferences.Editor store=prefs.edit();
        if(saved()==index)store.putString("themeId",ThemeBook.ALL[0].id).putInt("theme",0);
        for(String key:prefs.getAll().keySet())if(key.startsWith(entry.style.key("")))store.remove(key);
        store.apply();shelf.remove(index);
        for(Uri u:new Uri[]{entry.photo,entry.wall,entry.logo})releaseUnused(u);
        a.themeRemoved();
    }
    private void starState(TextView s,ThemeBook t){boolean on=starred(t);s.setText(on?"★":"☆");s.setSelected(on);s.setContentDescription((on?"取消收藏 ":"收藏 ")+t.title);}
    private final class Mini extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final RectF rect=new RectF();final Path clip=new Path();
        final ThemeBook t;final boolean dark;final int amount;Bitmap art,wall;
        final Draft entry;
        Mini(Draft d,boolean dark,Uri photo){super(a);entry=d;this.dark=dark;t=d.style;amount=d.wall==null?0:d.strength;
            if(photo!=null)images.load(photo,320,b->{art=b;invalidate();});
            if(d.wall!=null)images.load(d.wall,320,b->{wall=b;invalidate();});
        }
        void pill(Canvas c,float x,float y,float w,float h,float radius,int color){p.setColor(color);c.drawRoundRect(x,y,x+w,y+h,radius,radius,p);}
        void cut(Canvas c,float x,float y,float w,float h,float r){rect.set(x,y,x+w,y+h);clip.rewind();clip.addRoundRect(rect,r,r,Path.Direction.CW);c.clipPath(clip);}
        @Override protected void onDraw(Canvas c){
            float unit=getHeight()/144f,w=getWidth()/unit;
            if(unit<=0||w<1)return;
            int save=c.save();c.scale(unit,unit);cut(c,0,0,w,144,15);c.drawColor(t.page(dark));
            if(wall!=null){p.setColor(Color.WHITE);p.setAlpha(amount*255/100);ThemeArt.crop(c,wall,rect,p,entry.wallFocus,wall);}
            int alpha=entry.pane.alpha(t,dark,amount);
            int card=(t.surface(dark)&0xffffff)|(Math.round(alpha*2.55f)<<24);
            float left=(w-Math.min(w-18,198))/2,bw=w-2*left;int accent=t.color(dark,0);
            pill(c,left,10,bw,70,11,card);float aw=(bw-17)*.44f;
            int s=c.save();cut(c,left+5,15,aw,60,8);c.drawColor(ThemeBook.mix(t.page(dark),accent,.25f));
            if(art==null){
                float x=left+5+aw/2;int[] dots={0xff9ac89d,0xffffe6b7,0xfff59fb8};
                pill(c,x-1,21,2,36,1,0xffa97953);
                for(int i=0;i<3;i++){p.setColor(dots[i]);c.drawCircle(x,45-10*i,6.3f,p);}
            }else{p.setColor(Color.WHITE);ThemeArt.crop(c,art,rect,p,entry.focus(),art);}
            int clock=entry.pane.clock;p.setTextSize(9);p.setTextAlign(Paint.Align.CENTER);
            if(clock==PaneStyle.TOP||clock==PaneStyle.BOTTOM){
                int y=clock==PaneStyle.TOP?18:58; pill(c,left+8,y,aw-6,14,7,0xac14151a);
                p.setColor(Color.WHITE);c.drawText("08:24",left+5+aw*.5f,y+10,p);
            }
            c.restoreToCount(s);
            float x=left+aw+11,rw=bw-aw-17;
            boolean info=clock==PaneStyle.INFO;
            int worst=PaneStyle.worst(t,dark,amount,alpha);
            if(info){p.setColor(entry.pane.text(t.color(dark,3),dark,worst));c.drawText("08:24",x+13,24,p);}
            for(int i=0;i<4;i++){
                float y=info?30+i*11:20+i*14;
                pill(c,x,y,rw*.42f,2,1,t.color(dark,i));
                pill(c,x,y+4,rw*(i%2==0?.78f:.60f),3,1.5f,entry.pane.text(t.ink(dark),dark,worst));
            }
            pill(c,left,85,bw,39,10,card);
            for(int i=0;i<3;i++){
                pill(c,left+9,92+10*i,bw-18,4,2,ThemeBook.mix(t.surface(dark),accent,.13f));
                pill(c,left+9,92+10*i,(bw-18)*(.78f-i*.18f),4,2,t.bar(dark,i));
            }
            pill(c,w/2-34,118,68,19,10,ThemeBook.mix(t.surface(dark),accent,.09f));pill(c,w/2-30,122,22,11,6,accent);
            for(int i=0;i<3;i++){p.setColor(t.color(dark,i+1));c.drawCircle(w/2+i*12,127.5f,3,p);}
            c.restoreToCount(save);
        }
    }
    void open(int index){
        if(closed||dialog!=null||picking||decoding)return;
        draft=applied(index);present();
    }
    private void discard(){draft=null;hide();}
    private void hide(){Dialog old=dialog;dialog=null;if(old!=null)old.dismiss();}
    private void present(){
        if(closed||draft==null||a.isFinishing()||a.isDestroyed())return;
        hide();final Draft edit=draft;final ThemeBook t=edit.style;night=a.themeDark();
        Dialog win=new Dialog(a,night?R.style.NightPanel:R.style.DayPanel);dialog=win;
        win.requestWindowFeature(Window.FEATURE_NO_TITLE);win.setOnCancelListener(v->{if(dialog==win){dialog=null;draft=null;}});
        LinearLayout root=box(true);root.setBackgroundColor(t.page(night));
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i.consumeSystemWindowInsets();});
        LinearLayout title=box(false);title.setPadding(dp(16),dp(8),dp(12),dp(8));
        TextView head=text(t.title+" · 预览",21,t.ink(night));head.setTypeface(Typeface.create("sans-serif-medium",0));title.addView(head,flex());
        title.addView(action("取消",t,false,this::discard));root.addView(title);
        PaneControls.mount(a,root,edit,night,images,()->manage(edit),()->pick(PICK_WALL),()->pick(PICK_LOGO),this::present,
            ()->nameCopy(edit,false),()->documents.choose(true));
        LinearLayout bottom=box(true);bottom.setBackgroundColor(t.surface(night));bottom.setPadding(dp(16),dp(7),dp(16),dp(8));
        pair(bottom,action("重置本套",t,false,()->{edit.reset();present();}),action("应用到首页",t,true,this::apply));root.addView(bottom);
        win.setContentView(root);Window w=win.getWindow();w.setStatusBarColor(t.page(night));w.setNavigationBarColor(t.surface(night));w.getDecorView().setSystemUiVisibility(night?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        win.show();w.setLayout(-1,-1);root.requestApplyInsets();
        if(pendingFrame!=null){FrameEditor.open(a,edit,night,images,pendingWall,Composition.decode(pendingFrame));pendingFrame=null;}
    }
    private void pick(int request){
        picking=true;hide();
        Intent open=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try{a.startActivityForResult(open,request);}catch(ActivityNotFoundException|SecurityException e){picking=false;toast("未找到可用的图片选择器");present();}
    }
    boolean picked(int request,int result,Intent data){
        if(documents.picked(request,result,data,draft))return true;
        if(request>=PICK_CAST && request<PICK_CAST+Portraits.CAST.length){
            if(result!=android.app.Activity.RESULT_OK||data==null||data.getData()==null){manage(null);return true;}
            final Uri next=data.getData();
            if(!Portraits.local(next.toString())){toast("请从本地文档选择图片");manage(null);return true;}
            images.load(next,960,b->{
                if(closed)return;
                if(b==null){toast("图片不可用，已保留原图");manage(null);return;}
                try{a.getContentResolver().takePersistableUriPermission(next,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
                catch(RuntimeException ex){toast("无法保留图片授权，请从本机重新选择");manage(null);return;}
                saveCast(request-PICK_CAST,next);
            });return true;
        }
        if(request!=PICK_ART && request!=PICK_WALL && request!=PICK_LOGO)return false;
        picking=false;if(draft==null)return true;
        if(result!=android.app.Activity.RESULT_OK||data==null||data.getData()==null){present();return true;}
        final Uri uri=data.getData();final Draft edit=draft;decoding=true;
        images.load(uri,request==PICK_LOGO?640:request==PICK_ART?960:1600,b->{
            decoding=false;if(closed||edit!=draft)return;
            if(b==null)toast("图片不可读，保留原图");else if(request==PICK_LOGO){edit.logo=uri;if(edit.mark.mode!=IdentityStyle.BOTH)edit.mark.mode=IdentityStyle.IMAGE;}
            else edit.replace(request==PICK_WALL,uri);
            present();
        });return true;
    }
    private void toast(String s){Toast.makeText(a,s,Toast.LENGTH_SHORT).show();}
    void releaseUnused(Uri uri){
        if(uri==null||!Portraits.local(uri.toString()))return;
        if(IdentityStyle.referenced(prefs.getAll(),uri.toString()))return;
        try{a.getContentResolver().releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}
    }
    private boolean room(){
        if(!shelf.full())return true;
        toast("最多保存 24 套本地搭配，请先删除一套");return false;
    }
    private void previewImport(ThemeFile file){
        if(closed||draft!=null||library!=null&&library.isShowing()||detail!=null&&detail.isShowing()){
            toast("请关闭编辑窗口后重新导入");return;
        }
        night=a.themeDark();
        Draft local=applied(saved());
        Draft preview=new Draft(local.index,file.base,prefs);
        preview.photo=local.photo;preview.wall=local.wall;preview.logo=local.logo;preview.mark=local.mark;
        preview.artFocus=local.artFocus;preview.wallFocus=local.wallFocus;
        preview.strength=file.strength;preview.pane=file.pane;
        nameCopy(preview,true);
    }
    private void nameCopy(Draft source,boolean importing){
        if(!room())return;
        ThemeBook style=source.style;
        LinearLayout panel=box(true);panel.setPadding(dp(22),0,dp(22),dp(8));
        ScrollView scroll=new ScrollView(a);scroll.addView(panel);
        if(importing){
            panel.addView(new Mini(source,night,source.portrait()),-1,dp(144));
            PaneStyle p=source.pane;
            String[] clocks={"信息区","立绘顶部","立绘底部","隐藏"};
            panel.addView(text(style.title+" · 背景 "+source.strength+"% · 时钟："+clocks[p.clock]+
                "\n卡片不透明度 "+p.opacity+"% · 圆角 "+p.radius+" · 间距 "+p.gap+
                "\n玻璃："+(p.glass?"模糊 "+p.blur:"关闭")+" · 对比保护："+(p.contrast?"开":"关")+
                "\n将沿用当前本机配图、标识和立绘锁定。",14,style.ink(night)));
        }else panel.addView(text("保留草稿样式和本机配图，不切换当前主题。",14,style.ink(night)));
        EditText input=new EditText(a);input.setSingleLine();input.setHint("本地搭配名称（1–24 字）");
        input.setTextColor(style.ink(night));input.setHintTextColor(style.color(night,0));
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
        panel.addView(input,-1,-2);
        Dialog win=sheet(importing?"导入预览":"另存为").setView(scroll).setNegativeButton("取消",null).create();
        detail=win;
        panel.addView(action(importing?"保存并应用":"保存副本",style,true,()->{
            String name=input.getText().toString().trim();
            if(!ThemeShelf.valid(name)){input.setError("以文字或数字开头，可用空格、_、· 和 -");return;}
            if(shelf.taken(name)){input.setError("名称已存在");return;}
            if(closed||!room()||(!importing&&draft!=source))return;
            if(persist(source,shelf.create(name,style),importing))win.dismiss();
        }),-1,-2);
        win.show();
    }
    private void apply(){if(draft!=null)persist(draft,draft.style,true);}
    private boolean persist(Draft d,ThemeBook target,boolean activate){
        boolean copy=target!=d.style;
        Draft old=applied(d.index);
        ArrayList<Uri> retained=new ArrayList<>();
        try{
            for(Uri u:new Uri[]{d.locked?null:d.photo,d.wall,d.logo}){
                if(u==null||!Portraits.local(u.toString())||u.equals(old.photo)||u.equals(old.wall)||u.equals(old.logo)||retained.contains(u))continue;
                a.getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);retained.add(u);
            }
        }catch(RuntimeException e){for(Uri u:retained)releaseUnused(u);toast("无法长期读取这张图，请从本机文件重新选择");return false;}
        SharedPreferences.Editor store=prefs.edit();
        int index=copy?shelf.size():d.index;
        if(copy)store.putString(target.key("palette"),target.palette()).putString(target.key("name"),target.title);
        if(activate)store.putString("themeId",target.id).putInt("theme",index<4?index:0);
        // While locked copy the underlying assignment, never the pinned snapshot.
        if(copy||!d.locked&&!old.locked)store.putString(target.key("portrait"),d.photo==null?null:d.photo.toString())
            .putString(target.key("portrait.frame.v1"),d.artFocus.encode())
            .putLong(target.key("commonEpoch"),prefs.getLong("portraitEpoch",0));
        store.putString(target.key("wall"),d.wall==null?null:d.wall.toString())
            .putString(target.key("wall.frame.v1"),d.wallFocus.encode())
            .putInt(target.key("mark.mode"),d.mark.mode).putInt(target.key("mark.align"),d.mark.align)
            .putString(target.key("mark.text"),d.mark.text).putString(target.key("mark.uri"),d.logo==null?null:d.logo.toString())
            .putInt(target.key("strength"),d.strength)
            .putString(target.key("pane.v1"),d.pane.encode()).apply();
        if(copy)shelf.add(target);
        else for(Uri prior:new HashSet<Uri>(Arrays.asList(old.photo,old.wall,old.logo)))releaseUnused(prior);
        draft=null;hide();starsOnly=false;
        if(activate)a.acceptTheme(index);else if(gallery!=null)refreshGrid();
        toast((activate?"已应用 ":"已另存为 ")+target.title);
        return true;
    }
}
