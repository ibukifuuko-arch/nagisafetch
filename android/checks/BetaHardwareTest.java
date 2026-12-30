package cool.ibukifuuko.nagisafetch;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Synthetic frames only. No Android runtime, driver, sysfs or privilege required. */
public final class BetaHardwareTest {
    private static void vulkan() {
        int word = (1 << 22) | (3 << 12) | 261;
        assert VulkanStats.version(word).equals("1.3.261");
        assert VulkanStats.version((2 << 22) | (1023 << 12) | 4095).equals("2.1023.4095");
        for (int bad : new int[]{0, -1, 4096, word | (1 << 29)}) {
            assert VulkanStats.declared(bad).api.equals(Live.NA);
            assert VulkanStats.measured(bad, 1, "x", 0, null) == null;
        }
        VulkanStats d = VulkanStats.declared(word);
        assert d.api.equals("1.3.261 · 系统声明") && d.extensions.equals(Live.NA);
        assert d.driver.equals(Live.NA) && d.device.equals(Live.NA);
        VulkanStats v = VulkanStats.measured(word, -1, " Mali ", 0, new String[0]);
        assert v.api.equals("1.3.261 · 驱动实测") && v.device.equals("Mali");
        assert v.driver.equals("4294967295") && v.extensions.equals("0 个");
        assert VulkanStats.driver(Integer.MIN_VALUE).equals("2147483648");
        v = VulkanStats.measured(word, 0, null, 0, null);
        assert v.driver.equals("0") && v.device.equals(Live.NA) && v.extensions.equals(Live.NA);
    }
    private static void sleep() {
        long h = 3600000L, t = 59 * h;
        assert HardwareStats.duration(t).equals("59 小时 00 分 00 秒");
        assert HardwareStats.sleep(t, t).equals("未观测到深睡");
        assert HardwareStats.sleepRatio(t, t).equals("0.00%");
        assert HardwareStats.sleep(t, t - 999).contains("999 ms");
        assert HardwareStats.sleepRatio(t, t - 999).equals("<0.01%");
        assert HardwareStats.sleep(t, 40*h).equals("19 小时 00 分 00 秒");
        assert HardwareStats.sleepRatio(t, 40*h).equals("32.20%");
        assert HardwareStats.sleepRatio(1, 0).equals("100.00%");
        assert HardwareStats.sleepRatio(0, 0).equals(Live.NA);
        assert HardwareStats.sleep(1, -1).equals(Live.NA);
        assert HardwareStats.sleepRatio(-2, 1).equals(Live.NA);
        assert HardwareStats.sleep(t, t+1).equals(Live.NA);
    }
    private static void gpu() {
        assert GpuReadings.gedClock(" 4  850000 ") == 850000000;
        assert GpuReadings.gedClock("2 0") == 0;
        assert GpuReadings.gedLoad("31 3 66") == 31;
        assert GpuReadings.gedLoad("0 0 100") == 0;
        assert GpuReadings.gedLoad("0 101 0") < 0;
        assert GpuReadings.statusClock("[GPUEB] cur_gpu_freq: 850 MHz") == 850000000;
        assert GpuReadings.statusClock("GPU current frequency = 500000 kHz") == 500000000;
        assert GpuReadings.statusClock("cur_gpu_freq: 850000") < 0;
        assert GpuReadings.statusClock("cur_stack_freq: 500 MHz") < 0;
        assert GpuReadings.explicitPercent("85 %") == 85;
        assert GpuReadings.explicitPercent("85") < 0;
        for (String bad : new String[]{null, "", "-1", "Permission denied", "850000", "-2 450000", "3 700000 extra", "99999999999999999999"}) {
            assert GpuReadings.gedClock(bad) < 0;
            assert GpuReadings.gedLoad(bad) < 0;
        }
        String[] devices = {"gpu_mem", "13000000.mali", "gpu-bus", "../../gpu"};
        GpuNodes denied = GpuNodes.collect(path -> {throw new SecurityException();}, devices);
        assert denied.hz < 0 && denied.load < 0;
        GpuNodes absent = GpuNodes.collect(path -> {throw new IOException();}, null);
        assert absent.hz < 0 && absent.load < 0;
        Map<String,String> nodes = new HashMap<>();
        nodes.put("/sys/kernel/ged/hal/current_freqency", "9 620000");
        nodes.put("/sys/kernel/ged/hal/gpu_utilization", "22 0 78");
        GpuNodes ged = GpuNodes.collect(nodes::get, null);
        assert ged.hz == 620000000 && ged.load == 22;
        nodes.put("/sys/class/devfreq/13000000.mali/cur_freq", "0");
        nodes.put("/sys/class/devfreq/13000000.mali/load", "0%");
        // When both exist GED wins; independently check the zero devfreq fallback.
        GpuNodes preferred = GpuNodes.collect(nodes::get, devices);
        assert preferred.hz == 620000000 && preferred.load == 22;
        nodes.remove("/sys/kernel/ged/hal/current_freqency");
        nodes.remove("/sys/kernel/ged/hal/gpu_utilization");
        GpuNodes mali = GpuNodes.collect(path -> {
            assert !path.contains("gpu_mem") && !path.contains("gpu-bus") && !path.contains("..");
            return nodes.get(path);
        }, devices);
        assert mali.hz == 0 && mali.load == 0;
        Metrics.Sample sample = new Metrics().parse("gpuHz=0\ngpuPct=0");
        assert sample.value("GPU 频率").equals("0.0 MHz") && sample.value("GPU 负载").equals("0%");
        sample = new Metrics().parse("gpuHz=-1\ngpuPct=850000");
        assert sample.value("GPU 频率").equals(Live.NA) && sample.value("GPU 负载").equals(Live.NA);
    }
    private static void trend() {
        TrendWindow w = new TrendWindow();
        w.add(-1, 700000); assert w.size() == 0;
        w.add(100, 600000); assert w.position(0) == 1 && w.mean() == 600000;
        w.add(1100, 1200000); w.add(4100, -1);
        assert w.mean() == 900000 && w.peak() == 1200000;
        assert w.age(1) == 3000 && w.position(1) == .25f && w.span() == 4000;
        assert w.connected(1) && !w.connected(2);
        w.add(6100, 1800000); assert !w.connected(3) && w.mean() == 1200000;
        w.add(6100, 0); w.add(5100, 999999);
        assert w.size() == 4 && w.mean() == 900000;
        w.add(8100, 900000); w.add(15100, 1100000); assert !w.connected(5);
        w.clear(); assert w.size() == 0 && w.mean() == -1 && w.span() == 0;
        for (int i=0; i<=30; i++) w.add(2000L*i, i==0 ? 999999 : 800000);
        assert w.size() == 30 && w.span() == 58000 && w.mean() == 800000;
        w.clear(); w.add(0, 0); w.add(1, Long.MAX_VALUE); assert w.mean() < 0;
    }
    public static void main(String[] args) {
        vulkan(); sleep(); gpu(); trend();
        System.out.println("BETA_HARDWARE_OK Vulkan / sleep / GPU / trend");
    }
}
