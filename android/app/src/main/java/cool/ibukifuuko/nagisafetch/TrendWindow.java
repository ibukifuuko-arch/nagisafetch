package cool.ibukifuuko.nagisafetch;

/** Foreground, monotonic sample window. Missing values occupy real time but have no weight. */
final class TrendWindow {
    static final int LIMIT = 30;
    private final long[] stamp = new long[LIMIT], khz = new long[LIMIT];
    private int size;
    int size() { return size; }
    void clear() { size = 0; }
    long value(int i) { return khz[i]; }
    long age(int i) { return stamp[size - 1] - stamp[i]; }
    long span() { return size == 0 ? 0 : age(0); }
    float position(int i) { return span() == 0 ? 1 : (stamp[i] - stamp[0]) / (float)span(); }
    boolean connected(int i) {
        // No interpolation across missed frames or a pause of several sample intervals.
        return i > 0 && khz[i] > 0 && khz[i - 1] > 0 && stamp[i] - stamp[i - 1] <= 6000;
    }
    void add(long ms, long frequency) {
        if (ms < 0 || (size > 0 && ms < stamp[size - 1])) return;
        if (size > 0 && ms == stamp[size - 1]) size--;
        if (size == LIMIT) {
            size--;
            System.arraycopy(stamp, 1, stamp, 0, size);
            System.arraycopy(khz, 1, khz, 0, size);
        }
        stamp[size] = ms;
        khz[size++] = frequency > 0 && frequency < 20_000_000 ? frequency : -1;
    }
    long peak() {
        long max = 0;
        for (int i = 0; i < size; i++) max = Math.max(max, khz[i]);
        return max;
    }
    long mean() {
        int n = 0; long sum = 0;
        for (int i = 0; i < size; i++) if (khz[i] > 0) { n++; sum += khz[i]; }
        return n == 0 ? -1 : Math.round(sum / (double)n);
    }
}
