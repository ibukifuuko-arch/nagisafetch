package cool.ibukifuuko.nagisafetch;

/** Immutable source focus and cover multiplier. Box coordinates are fractions of the original. */
final class Composition {
    static final Composition CENTER=new Composition(.5,.5,1);
    final double x,y,zoom;
    Composition(double x,double y,double zoom){
        this.x=limit(x,0,1,.5);this.y=limit(y,0,1,.5);this.zoom=limit(zoom,1,4,1);
    }
    private static double limit(double n,double lo,double hi,double fallback){
        return Double.isFinite(n)?Math.max(lo,Math.min(hi,n)):fallback;
    }
    String encode(){return x+","+y+","+zoom;}
    static Composition decode(String value){
        if(value==null||value.length()>96)return CENTER;
        String[] parts=value.split(",",-1);
        if(parts.length!=3)return CENTER;
        try{return new Composition(Double.parseDouble(parts[0]),Double.parseDouble(parts[1]),Double.parseDouble(parts[2]));}
        catch(NumberFormatException bad){return CENTER;}
    }
    static final class Box {
        final double left,top,width,height;
        Box(double x,double y,double w,double h){
            width=w;height=h;left=limit(x-w/2,0,1-w,0);top=limit(y-h/2,0,1-h,0);
        }
    }
    Box box(double sw,double sh,double w,double h){
        if(!(sw>0&&sh>0&&w>0&&h>0)||!Double.isFinite(sw+sh+w+h))return null;
        double aspect=(w/h)/(sw/sh);
        double bw=Math.min(1,aspect)/zoom,bh=Math.min(1,1/aspect)/zoom;
        return bw>0&&bh>0?new Box(x,y,bw,bh):null;
    }
    // Map the source point under the previous centroid to the new centroid, then clamp.
    Composition gesture(double sw,double sh,double w,double h,double fromX,double fromY,double toX,double toY,double factor){
        Box old=box(sw,sh,w,h);
        if(old==null||!Double.isFinite(fromX+fromY+toX+toY)||!(factor>0)||!Double.isFinite(factor))return this;
        double z=Math.max(1,Math.min(4,zoom*factor));
        double bw=old.width*zoom/z,bh=old.height*zoom/z;
        double nx=old.left+fromX/w*old.width+(.5-toX/w)*bw;
        double ny=old.top+fromY/h*old.height+(.5-toY/h)*bh;
        return new Composition(limit(nx,bw/2,1-bw/2,.5),limit(ny,bh/2,1-bh/2,.5),z);
    }
    static final class Edit {
        final Composition original;
        Composition value;
        Edit(Composition start){original=value=start;}
        Composition finish(boolean accept){return accept?value:original;}
    }
}
