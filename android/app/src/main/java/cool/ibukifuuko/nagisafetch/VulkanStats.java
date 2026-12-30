package cool.ibukifuuko.nagisafetch;

/** Vulkan Android uses variant 0. The vendor's driver word is not an API version. */
final class VulkanStats {
    final String api, driver, device, extensions;
    static String version(int word) {
        int major = (word >>> 22) & 0x7f;
        if (word >>> 29 != 0 || major == 0) return Live.NA;
        return major + "." + ((word >>> 12) & 1023) + "." + (word & 4095);
    }
    static String driver(int word) { return Integer.toUnsignedString(word); }
    final String[] entries;
    final int vendor, raw;
    private VulkanStats(String api, String driver, String device, int vendor, int raw, String[] entries) {
        this.api = api; this.driver = driver; this.device = device;
        this.vendor = vendor; this.raw = raw; this.entries = entries;
        this.extensions = entries == null ? Live.NA : entries.length + " 个";
    }
    String hex() { return String.format(java.util.Locale.ROOT, "0x%08X", raw); }
    String mali(String glVendor, String renderer, String version) {
        if (vendor != 0x13B5 || !"ARM".equalsIgnoreCase(glVendor) || !device.equalsIgnoreCase(renderer)
                || !device.matches("(?i)Mali-[GT][0-9]+(?: M[CP][0-9]+)?") || version == null) return "";
        java.util.regex.Matcher token = java.util.regex.Pattern.compile("(?<![a-zA-Z0-9])r([0-9]{1,4})p([0-9]{1,4})(?![a-zA-Z0-9])").matcher(version);
        int r = raw >>> 22, p = (raw >>> 12) & 1023;
        if (!token.find() || Integer.parseInt(token.group(1)) != r || Integer.parseInt(token.group(2)) != p || token.find()) return "";
        return "r" + r + "p" + p + "（" + r + "." + p + "." + (raw & 4095) + "）";
    }
    static String extension(byte[] bytes, int spec) {
        int end = 0;
        while (end < 256 && bytes[end] != 0) end++;
        if (end == 0 || end == 256) return null;
        String name = new String(bytes, 0, end, java.nio.charset.StandardCharsets.US_ASCII);
        return name.matches("VK_[a-zA-Z0-9_]+") ? name + "\nspecVersion " + Integer.toUnsignedString(spec) : null;
    }
    java.util.List<String> search(String text) {
        java.util.List<String> hits = new java.util.ArrayList<>();
        String key = text.trim().toLowerCase(java.util.Locale.ROOT);
        if (entries != null) for (String row : entries)
            if (row.toLowerCase(java.util.Locale.ROOT).contains(key)) hits.add(row);
        return hits;
    }
    static VulkanStats declared(int word) {
        String api = version(word);
        return new VulkanStats(Live.NA.equals(api) ? Live.NA : api + " · 系统声明", Live.NA, Live.NA, 0, 0, null);
    }
    static VulkanStats measured(int word, int rawDriver, String name, int vendor, String[] entries) {
        String api = version(word);
        if (Live.NA.equals(api)) return null;
        return new VulkanStats(api + " · 驱动实测", driver(rawDriver),
                name == null || name.trim().isEmpty() ? Live.NA : name.trim(),
                vendor, rawDriver, entries);
    }
}
