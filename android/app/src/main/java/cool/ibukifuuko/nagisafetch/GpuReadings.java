package cool.ibukifuuko.nagisafetch;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Node-specific formats only. Never infer units from the size of an unlabelled number. */
final class GpuReadings {
    private static final Pattern GED_FREQ = Pattern.compile("[0-9]{1,3}\\s+([0-9]{1,7})");
    private static final Pattern GED_USE = Pattern.compile("([0-9]{1,3})\\s+([0-9]{1,3})\\s+([0-9]{1,3})");
    private static final Pattern PERCENT = Pattern.compile("([0-9]{1,3})\\s*%?");
    private static final Pattern CLOCK = Pattern.compile("([0-9]{1,10})\\s*(MHz|kHz|Hz)", Pattern.CASE_INSENSITIVE);
    private static final Pattern GPU_STATUS = Pattern.compile(
            "(?i)(?:\\[(?:GPU|GPUEB)\\]\\s*)?(?:cur(?:rent)?[ _]+gpu[ _]+freq(?:uency)?|gpu[ _]+cur(?:rent)?[ _]+freq(?:uency)?)\\s*[:=]\\s*(.+)");
    private static String clean(String text) { return text == null ? "" : text.trim(); }
    static long hz(long value) {
        return value == 0 || (value >= 1_000_000 && value <= 5_000_000_000L) ? value : -1;
    }
    static long devfreq(String text) {
        String s = clean(text);
        return s.matches("[0-9]{1,10}") ? hz(Long.parseLong(s)) : -1;
    }
    static long labelled(String text) {
        Matcher m = CLOCK.matcher(clean(text));
        if (!m.matches()) return -1;
        long scale = m.group(2).equalsIgnoreCase("MHz") ? 1_000_000 : m.group(2).equalsIgnoreCase("kHz") ? 1000 : 1;
        return hz(Long.parseLong(m.group(1)) * scale);
    }
    static long gedClock(String text) {
        // GED hal/current_freqency: OPP index followed by clock in kHz. A lone integer is ambiguous.
        Matcher m = GED_FREQ.matcher(clean(text));
        return m.matches() ? hz(Long.parseLong(m.group(1)) * 1000) : labelled(text);
    }
    private static final Pattern REAL = Pattern.compile("\\[GPU\\s+REALOPP\\]\\s+FmeterFreq:\\s*([0-9]{1,7}),\\s*Con1Freq:\\s*[0-9]+,\\s*ReguVolt:\\s*[0-9]+,\\s*ReguVsram:\\s*[0-9]+");
    private static final Pattern OPP = Pattern.compile("\\[GPU\\s+OPP\\]\\s+Index:\\s*[0-9]+,\\s*Freq:\\s*([0-9]{1,7}),\\s*Volt:\\s*[0-9]+,\\s*Vsram:\\s*[0-9]+");
    static long opp(String text, boolean measured) {
        Matcher m = (measured ? REAL : OPP).matcher(clean(text));
        return m.matches() ? hz(Long.parseLong(m.group(1)) * 1000) : -1;
    }
    static long statusClock(String text) {
        Matcher m = GPU_STATUS.matcher(clean(text));
        return m.matches() ? labelled(m.group(1)) : -1;
    }
    static int percentage(String text) {
        Matcher m = PERCENT.matcher(clean(text));
        if (!m.matches()) return -1;
        int n = Integer.parseInt(m.group(1));
        return n <= 100 ? n : -1;
    }
    static int explicitPercent(String text) { return clean(text).endsWith("%") ? percentage(text) : -1; }
    static int gedLoad(String text) {
        // loading, blocked, idle. Other layouts are not implicitly a percentage.
        Matcher m = GED_USE.matcher(clean(text));
        if (!m.matches()) return explicitPercent(text);
        int loading = percentage(m.group(1));
        return percentage(m.group(2)) < 0 || percentage(m.group(3)) < 0 ? -1 : loading;
    }
    static String clockText(String raw) {
        long n = devfreq(raw);
        return n < 0 ? Live.NA : String.format(Locale.US, "%.1f MHz", n / 1_000_000d);
    }
    static String loadText(String raw) {
        int n = percentage(raw);
        return n < 0 ? Live.NA : n + "%";
    }
}
