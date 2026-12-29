package cool.ibukifuuko.nagisafetch;
public class ReadingsTest {
    public static void main(String[] args){
        Metrics m=new Metrics();
        assert m.parse("failure=访问受限\ncpu0.cur=700000").value("CPU 使用率").equals("访问受限");
        assert m.parse("cpu=1 2 3 4 0 0 0 0\ncpu0=0 0 0 0 0").value("CPU 使用率").startsWith("采样");
        Metrics.Sample r=m.parse("cpu=3 2 3 10 0 0 0 0\ncpu0=10 0 0 10 0\ncpu0.cur=700000\nzone.0=cpu-0|42000\nzone.1=cpu1|46100\ngpuHz=800000000\ngpuPct=72%\ncharge_full=4785000\nSwapTotal:=4096\nSwapFree:=3072\nzram=99 77 1048576");
        assert r.value("CPU 使用率").equals("25%");assert r.cores.get(0).contains("50%");
        assert r.value("CPU0 频率").equals("700.0 MHz");assert r.value("CPU 热区").equals("46.1 °C");
        assert r.value("GPU 频率").equals("800.0 MHz");assert r.value("GPU 负载").equals("72%");
        assert r.value("满充容量").equals("4785 mAh");assert r.value("设计容量").equals(Metrics.UNKNOWN);
        assert r.value("Swap 已用").equals("1.0 MiB / 4.0 MiB");assert r.value("ZRAM0 实占").equals("1.0 MiB");
        assert m.parse("gpuPct=600").value("GPU 负载").equals(Metrics.UNKNOWN);
        assert m.parse("cpu=1 2 0 10").value("CPU 使用率").startsWith("采样");
        System.out.println("14 checks passed");System.out.print(DeviceProbe.PROGRAM);
    }
}
