package cool.ibukifuuko.nagisafetch;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;

/** App / Shizuku read the same allowlist. No shell, writes or recursive discovery. */
final class GpuNodes {
    private static final String KGSL = "/sys/class/kgsl/kgsl-3d0/";
    private static final String MALI = "/sys/class/misc/mali0/device/";
    private static final String GED = "/sys/kernel/ged/hal/";
    private static final String DEV = "/sys/class/devfreq/";
    long hz = -1;
    int load = -1;
    interface Reader { String line(String path) throws IOException; }
    private static String get(Reader reader, String path) {
        try {
            String s = reader.line(path);
            return s == null || s.length() > 256 ? "" : s.trim();
        } catch (IOException | SecurityException unavailable) { return ""; }
    }
    static GpuNodes read() {
        String[] devices = null;
        try { devices = new File(DEV).list(); } catch (SecurityException ignored) { }
        GpuNodes result = collect(Live::line, devices);
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/gpufreqv2/gpufreq_status"), 1024)) {
            for (int i = 0; i < 12; i++) {
                String s = r.readLine();
                if (s == null) break;
                result.status(s);
            }
        } catch (IOException | SecurityException ignored) { }
        return result;
    }
    String source = "devfreq";
    boolean gedLoad;
    private int rank;
    private void offer(long value, int priority, String label) {
        if (value >= 0 && priority > rank) { hz=value; rank=priority; source=label; }
    }
    private void status(String s) {
        if (s == null || s.length() > 256) return;
        offer(GpuReadings.opp(s,true), 4, "FmeterFreq");
        offer(GpuReadings.opp(s,false), 2, "GPU OPP");
        offer(GpuReadings.statusClock(s), 1, "gpufreq");
    }
    private void ged(String clock, String usage) {
        offer(GpuReadings.gedClock(clock), 3, "GED");
        int n = GpuReadings.gedLoad(usage);
        if (n >= 0) { load=n; gedLoad=true; }
    }
    static GpuNodes frame(java.util.Map<String,String> d) {
        GpuNodes g = new GpuNodes();
        g.hz = GpuReadings.devfreq(d.get("maliHz"));
        if (g.hz < 0) g.hz = GpuReadings.devfreq(d.get("gpuHz"));
        g.load = GpuReadings.percentage(d.get("gpuPct"));
        g.source = d.getOrDefault("gpuSource", d.containsKey("maliHz") ? "devfreq" : "");
        g.gedLoad = "GED".equals(d.get("loadSource"));
        g.ged(d.get("gedClock"), d.get("gedLoad"));
        for (int i=0;i<12;i++) g.status(d.get("gpuStatus"+i));
        return g;
    }
    String clockText() {
        return hz < 0 ? Live.NA : GpuReadings.clockText(Long.toString(hz)) + (source.isEmpty() ? "" : " · " + source);
    }
    String loadText() { return load < 0 ? Live.NA : load + (gedLoad ? "% · GED" : "%"); }
    static GpuNodes collect(Reader reader, String[] devices) {
        GpuNodes g = new GpuNodes();
        g.hz = GpuReadings.devfreq(get(reader, KGSL + "devfreq/cur_freq"));
        g.load = GpuReadings.percentage(get(reader, KGSL + "gpu_busy_percentage"));
        if (devices != null) for (String name : devices) {
            if (g.hz >= 0 && g.load >= 0) break;
            if (!name.matches("(?i)(?:[a-f0-9]+[.])?(?:gpu|mali|kgsl-3d)[0-9]*")) continue;
            String root = DEV + name + "/";
            if (g.hz < 0) g.hz = GpuReadings.devfreq(get(reader, root + "cur_freq"));
            if (g.load < 0) g.load = GpuReadings.explicitPercent(get(reader, root + "load"));
            if (g.load < 0) g.load = GpuReadings.explicitPercent(get(reader, root + "device/utilization"));
        }
        if (g.hz < 0) g.hz = GpuReadings.devfreq(get(reader, MALI + "devfreq/cur_freq"));
        if (g.load < 0) g.load = GpuReadings.explicitPercent(get(reader, MALI + "utilization"));
        if (g.load < 0) g.load = GpuReadings.explicitPercent(get(reader, MALI + "gpu_utilization"));
        if (g.hz < 0) g.hz = GpuReadings.devfreq(get(reader, DEV + "13000000.mali/cur_freq"));
        g.ged(get(reader, GED + "current_freqency"), get(reader, GED + "gpu_utilization"));
        if (g.rank == 0) g.offer(GpuReadings.gedClock(get(reader, GED + "current_freq")), 3, "GED");
        return g;
    }
}
