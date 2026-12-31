package cool.ibukifuuko.nagisafetch;

public final class HardwareStatsTest {
    public static void main(String[] args) {
        assert HardwareStats.current(-1250000).equals("-1250 mA");
        assert HardwareStats.current(1079000).equals("1079 mA");
        assert HardwareStats.voltage(4120).equals("4.120 V");
        assert HardwareStats.power(-1250000, 4120).equals("-5.15 W");
        assert HardwareStats.power(2500000, 4000).equals("10.00 W");
        assert HardwareStats.power(0, 4000).equals("0.00 W");
        // Vendor HALs that sign charging current negative must be normalised.
        int sign = HardwareStats.convention(1, -1079000, 2);
        assert sign == -1;
        assert HardwareStats.current(HardwareStats.oriented(-1079000, sign)).equals("1079 mA");
        assert HardwareStats.power(HardwareStats.oriented(-1079000, sign), 4439).equals("4.79 W");
        assert HardwareStats.oriented(820000, sign) == -820000;
        assert HardwareStats.convention(sign, 820000, 3) == -1;
        assert HardwareStats.convention(sign, 900000, 2) == 1;
        assert HardwareStats.convention(1, 1079000, 2) == 1;
        assert HardwareStats.convention(-1, 820000, 3) == -1;
        for (int status : new int[]{-1, 0, 1, 4, 5}) {
            assert HardwareStats.convention(-1, -1079000, status) == -1;
        }
        assert HardwareStats.convention(1, 0, 2) == 1;
        assert HardwareStats.convention(1, Long.MIN_VALUE, 2) == 1;
        assert HardwareStats.oriented(Long.MIN_VALUE, -1) == Long.MIN_VALUE;
        for (long ua : new long[]{Long.MIN_VALUE, Long.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, -1}) {
            assert Live.NA.equals(HardwareStats.current(ua));
            assert Live.NA.equals(HardwareStats.power(ua, 4100));
        }
        for (int mv : new int[]{0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
            assert Live.NA.equals(HardwareStats.voltage(mv));
            assert Live.NA.equals(HardwareStats.power(1000000, mv));
        }
        assert HardwareStats.memory(8L << 30).equals("8192.0 MiB");
        assert HardwareStats.memory(-1).equals(Live.NA);
        assert HardwareStats.sleep(3662999, 1000).equals("1 小时 01 分 01 秒");
        assert HardwareStats.sleep(1, 2).equals(Live.NA);
        Metrics m = new Metrics();
        Metrics.Sample s = m.parse("failure=访问受限\ncpu0.min=300000\ncpu0.max=1800000\ncpu0.cur=700000\n"
                + "cpu2.max=1800000\ncpu3.max=3100000\ncpu3.cur=1150000\ncpu4.cur=2147483647\ncpu6.min=400000");
        assert s.cores.size() == 5;
        assert s.cores.get(0).contains("当前 700.0 MHz") && s.cores.get(0).contains("300.0 MHz – 1800.0 MHz");
        assert s.value("最高频率分组").equals("3100.0 MHz · CPU 3\n1800.0 MHz · CPU 0, 2");
        assert s.peakCurrentKhz == 1150000 && s.value("当前最高频率").equals("1150.0 MHz");
        assert s.value("CPU 使用率").equals(Metrics.DENIED);
        s = m.parse("cpu0.cur=0\ncpu1.max=3000000\ncpu1.cur=unknown\ncpu2.cur=-3");
        assert s.peakCurrentKhz < 0 && s.value("当前最高频率").equals(Live.NA);
        assert m.parse("cpu0.cur=700000\ncpu1.min=900000\ncpu1.max=200000").value("最高频率分组").equals(Live.NA);
        System.out.println("HARDWARE_STATS_OK");
    }
}
