package cool.ibukifuuko.nagisafetch;

public final class CompositionTest {
    static void near(double a,double b){assert Math.abs(a-b)<1e-9:a+" != "+b;}
    public static void main(String[] args){
        Composition base=Composition.decode(null);
        assert base==Composition.CENTER&&Composition.decode("bad")==base;
        Composition.Box old=base.box(200,100,100,100);
        near(old.left,.25);near(old.width,.5);near(old.height,1);near(old.top,0);
        assert base.box(0,100,100,100)==null&&base.box(1,1,1,0)==null;
        assert base.box(Double.NaN,1,10,10)==null;
        assert base.gesture(1,1,0,2,1,1,1,1,2)==base;
        assert base.gesture(1,1,1,1,0,0,0,0,Double.POSITIVE_INFINITY)==base;
        Composition safe=Composition.decode("NaN,Infinity,-Infinity");
        assert safe.encode().equals(base.encode());
        Composition pan=base.gesture(200,100,100,100,10,10,30,90,1);
        near(pan.x,.4);near(pan.y,.5);
        Composition.Edit child=new Composition.Edit(pan);
        child.value=pan.gesture(200,100,100,100,75,25,75,25,2);
        assert child.finish(false)==pan&&child.finish(true)==child.value;
        Composition.Box after=child.value.box(200,100,100,100);
        near(after.left+.75*after.width,.525);near(after.top+.25*after.height,.25);
        assert Composition.decode(child.value.encode()).encode().equals(child.value.encode());
        int count=0;
        for(int sw:new int[]{1,713,1600})for(int sh:new int[]{1,911,1440})
        for(int w:new int[]{360,800})for(double z:new double[]{.1,1,2.4,4,10})
        for(int dx:new int[]{-5000,0,5000})for(int dy:new int[]{-5000,0,5000}){
            int h=1160-w;
            Composition v=base.gesture(sw,sh,w,h,0,0,dx,dy,z);
            Composition.Box b=v.box(sw,sh,w,h);
            assert b.left>=0&&b.top>=0&&b.width>0&&b.height>0;
            assert b.left+b.width<=1&&b.top+b.height<=1;
            near(v.zoom,Math.min(4,Math.max(1,z)));
            near(b.width*sw/(b.height*sh),(double)w/h);count++;
        }
        System.out.println("COMPOSITION_OK bounds="+count+" legacy pan pinch cancel roundtrip invalid");
    }
}
