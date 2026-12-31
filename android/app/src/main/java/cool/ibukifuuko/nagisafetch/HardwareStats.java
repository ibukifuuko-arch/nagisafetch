package cool.ibukifuuko.nagisafetch;

import java.util.Locale;

/** Unit conversions for Android's signed battery current and sticky voltage. */
final class HardwareStats {
    private HardwareStats() {}
    private static boolean validCurrent(long ua) {
        // Some HALs expose a widened int sentinel instead of Long.MIN_VALUE.
        return ua > Integer.MIN_VALUE && ua < Integer.MAX_VALUE && ua != -1;
    }
    private static boolean validVoltage(int mv) {
        return mv > 0 && mv != Integer.MAX_VALUE;
    }
    /** AOSP signs current into the battery positive; some vendor HALs invert it. */
    private static long flip(long ua) {
        return validCurrent(ua) ? -ua : ua;
    }
    /** Learns this device's sign convention from a sample whose direction is known. */
    static int convention(int known, long ua, int status) {
        if (!validCurrent(ua) || ua == 0) return known;
        if (status == 2) return ua > 0 ? 1 : -1;  // BATTERY_STATUS_CHARGING: current flows in
        if (status == 3) return ua > 0 ? -1 : 1;  // BATTERY_STATUS_DISCHARGING: current flows out
        return known;
    }
    /** Applies the learned convention, so positive always means charging. */
    static long oriented(long ua, int convention) {
        return convention < 0 ? flip(ua) : ua;
    }
    static String current(long ua) {
        return validCurrent(ua) ? String.format(Locale.US, "%.0f mA", ua / 1000d) : Live.NA;
    }
    static String voltage(int mv) {
        return validVoltage(mv) ? String.format(Locale.US, "%.3f V", mv / 1000d) : Live.NA;
    }
    static String power(long ua, int mv) {
        if (!validCurrent(ua) || !validVoltage(mv)) return Live.NA;
        return String.format(Locale.US, "%.2f W", (ua / 1_000_000d) * (mv / 1000d));
    }
    static String memory(long bytes) {
        return bytes < 0 ? Live.NA : String.format(Locale.US, "%.1f MiB", bytes / 1048576d);
    }
    static String duration(long ms) {
        if (ms < 0) return Live.NA;
        long s = ms / 1000;
        return String.format(Locale.US, "%d 小时 %02d 分 %02d 秒", s / 3600, s / 60 % 60, s % 60);
    }
    static long asleep(long elapsed, long uptime) {
        return uptime < 0 || elapsed < uptime ? -1 : elapsed - uptime;
    }
    static String sleep(long elapsed, long uptime) {
        long ms = asleep(elapsed, uptime);
        if (ms < 0) return Live.NA;
        if (ms == 0) return "未观测到深睡";
        return ms < 1000 ? "不足 1 秒（" + ms + " ms）" : duration(ms);
    }
    static String sleepRatio(long elapsed, long uptime) {
        long ms = asleep(elapsed, uptime);
        if (ms < 0 || elapsed == 0) return Live.NA;
        double pct = 100d * ms / elapsed;
        return pct > 0 && pct < .01 ? "<0.01%" : String.format(Locale.US, "%.2f%%", pct);
    }
}
