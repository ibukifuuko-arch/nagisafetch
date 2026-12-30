package cool.ibukifuuko.nagisafetch;

/** One editable value object per theme. No media, UI state, permissions or sampling settings here. */
final class PaneStyle {
    static final int INFO=0, TOP=1, BOTTOM=2, HIDDEN=3;
    int opacity=55, blur=8, radius=24, gap=12, clock=INFO;
    boolean glass=true, contrast=true;

    static int limit(int v,int min,int max){return Math.max(min,Math.min(max,v));}
    String encode(){
        return opacity+","+blur+","+radius+","+gap+","+clock+","+(glass?1:0)+","+(contrast?1:0);
    }
    static PaneStyle decode(String raw){
        PaneStyle p=new PaneStyle();
        if(raw==null||raw.length()>90)return p;
        String[] tokens=raw.split(",",-1);
        if(tokens.length!=7)return p;
        int[] v=new int[7];
        try{for(int i=0;i<v.length;i++)v[i]=Integer.parseInt(tokens[i]);}
        catch(NumberFormatException invalid){return p;}
        p.opacity=limit(v[0],20,100);p.blur=limit(v[1],0,24);
        p.radius=limit(v[2],0,36);p.gap=limit(v[3],0,28);
        p.clock=v[4]>=INFO&&v[4]<=HIDDEN?v[4]:INFO;
        p.glass=v[5]!=0;p.contrast=v[6]!=0;
        return p;
    }
    private static double channel(int c){
        double x=(c&255)/255.;return x<=.04045?x/12.92:Math.pow((x+.055)/1.055,2.4);
    }
    static double light(int color){return .2126*channel(color>>16)+.7152*channel(color>>8)+.0722*channel(color);}
    static double ratio(int a,int b){double x=light(a)+.05,y=light(b)+.05;return Math.max(x,y)/Math.min(x,y);}
    static int worst(ThemeBook t,boolean night,int imageAmount,int alpha){
        // Both blends are monotone in each wallpaper channel. Pick the endpoint closest to the text.
        int under=ThemeBook.mix(t.page(night),night?0xffffffff:0xff000000,limit(imageAmount,0,100)/100f);
        return ThemeBook.mix(under,t.surface(night),alpha/100f);
    }
    int alpha(ThemeBook t,boolean night,int amount){
        if(amount<=0)return 100;
        int a=opacity;
        if(contrast){
            int text=night?0xffffffff:0xff000000;
            while(a<100 && ratio(text,worst(t,night,amount,a))<4.75)a++;
        }
        return a;
    }
    int text(int original,boolean night,int worst){
        if(!contrast)return original;
        int endpoint=night?0xffffffff:0xff000000;
        for(int i=0;i<=20;i++){
            int v=ThemeBook.mix(original,endpoint,i/20f);
            if(ratio(v,worst)>=4.65)return v;
        }
        return endpoint;
    }
    int blurFor(int strength,int actual){return glass && strength>0 && actual<100?blur:0;}
    // Sliding-window box pass, transposed as we write. Cost is linear even at the largest radius.
    static void pass(int[] src,int[] dest,int width,int height,int radius){
        int n=2*radius+1;
        for(int y=0;y<height;y++){
            int a=0,r=0,g=0,b=0,base=y*width;
            for(int k=-radius;k<=radius;k++){
                int p=src[base+limit(k,0,width-1)];
                a+=p>>>24;r+=(p>>16)&255;g+=(p>>8)&255;b+=p&255;
            }
            for(int x=0;x<width;x++){
                dest[x*height+y]=(a/n<<24)|(r/n<<16)|(g/n<<8)|(b/n);
                int first=src[base+Math.max(0,x-radius)],last=src[base+Math.min(width-1,x+radius+1)];
                a+=(last>>>24)-(first>>>24);r+=((last>>16)&255)-((first>>16)&255);
                g+=((last>>8)&255)-((first>>8)&255);b+=(last&255)-(first&255);
            }
        }
    }
}
