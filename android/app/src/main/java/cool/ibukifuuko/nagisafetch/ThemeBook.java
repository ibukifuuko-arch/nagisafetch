package cool.ibukifuuko.nagisafetch;

/** IDs, not translated labels or list positions, own styles and local artwork. */
final class ThemeBook {
    final String id,title,subtitle;
    private final String inherited;
    String palette(){return inherited==null?id:inherited;}
    ThemeBook(String uid,String name,ThemeBook base){
        id=uid;title=name;subtitle="本地 · "+base.title;inherited=base.palette();
        paper=base.paper;night=base.night;colors=base.colors;
    }
    private final int paper,night;
    private final int[] colors;
    private ThemeBook(String id,String title,String subtitle,int paper,int night,int... colors){
        this.id=id;this.title=title;this.subtitle=subtitle;inherited=null;
        this.paper=0xff000000|paper;this.night=0xff000000|night;this.colors=colors.clone();
    }
    // The first four maintain the 0.6 preference order. Groups: hardware, system, display, time.
    static final ThemeBook[] ALL={
        new ThemeBook("nagisa","Nagisa","樱花坡道",0xfff6f4,0x231b20,0x88475f,0x87465c,0x78502b,0x8c4159),
        new ThemeBook("nord","Nord","冰川蓝",0xeff5fb,0x19202b,0x335d83),
        new ThemeBook("iris","Iris","藤花紫",0xf7f2ff,0x211c2b,0x694584),
        new ThemeBook("matcha","Matcha","抹茶绿",0xf2f7ef,0x19251d,0x316448),
        new ThemeBook("dango","Dango","三色团子",0xfff8eb,0x241f1c,0x446332,0x923d5a,0x78501d,0x873a3a),
        new ThemeBook("sora","Sora","四季晴空",0xf0f7fc,0x152430,0x255e8d,0x28635a,0x71428c,0x914137),
        new ThemeBook("dracula","Dracula","午夜紫",0xf5f1fe,0x242532,0x663f95),
        new ThemeBook("gruvbox","Gruvbox","秋日暖橙",0xfff3db,0x242321,0x894521),
        new ThemeBook("kanagawa","Kanagawa","青墨海浪",0xedf6f3,0x1b202e,0x235963),
        new ThemeBook("rose","Rose","玫瑰红",0xfff0f3,0x291a22,0x93304e),
        new ThemeBook("arch","Arch","天际蓝",0xedf7ff,0x111f2a,0x005e87)
    };
    static int resolve(String id,int legacy){
        for(int i=0;i<ALL.length;i++)if(ALL[i].id.equals(id))return i;
        return legacy>=0 && legacy<4 ? legacy:0;
    }
    static int clamp(int n){return Math.max(0,Math.min(75,n));}
    String key(String field){return "atelier."+id+"."+field;}
    static int mix(int a,int b,float t){
        int out=0xff000000;
        for(int shift=0;shift<=16;shift+=8)out|=Math.round(((a>>>shift)&255)*(1-t)+((b>>>shift)&255)*t)<<shift;
        return out;
    }
    int page(boolean dark){return dark?night:paper;}
    int color(boolean dark,int group){
        int c=colors[group%colors.length]|0xff000000;
        return dark?mix(c,0xffffffff,.63f):c;
    }
    int ink(boolean dark){return mix(dark?0xfffdfaff:0xff14151b,color(dark,0),.16f);}
    int surface(boolean dark){return mix(page(dark),0xffffffff,dark?.045f:.8f);}
    int bar(boolean dark,int group){
        if(!palette().equals("dango"))return color(dark,group);
        int[] hues=dark?new int[]{0xffa8ce8d,0xffffaec5,0xffffedbc,0xffeb9393}:
                new int[]{0xff71995b,0xffda809d,0xffddae59,0xffa35c56};
        return hues[group%4];
    }
    static int group(String name){
        switch(name){
        case "数据分区": case "存储": case "设备详情": case "操作系统": case "内核": case "可用空间": return 1;
        case "剩余电量": case "电池与温度": case "分辨率": case "充电状态": case "屏幕密度": case "刷新率":return 2;
        case "开机时长": case "运行时间": case "电池温度": case "系统热状态": case "热区 · 同类最高读数":return 3;
        default:return 0;
        }
    }
}
