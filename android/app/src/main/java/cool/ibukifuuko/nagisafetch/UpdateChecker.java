package cool.ibukifuuko.nagisafetch;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.net.ssl.HttpsURLConnection;

/** Reads a small public manifest and verifies the APK digest before handing it to the installer. */
final class UpdateChecker {
    static final String[] MANIFESTS = {
            "https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/android/releases/update.json",
            "https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/android/update.json"
    };
    static final String USER_AGENT = "NagisaFetch-Android-Update";
    private static final int META_LIMIT = 16 * 1024;
    private static final long APK_LIMIT = 40L * 1024 * 1024;

    interface Progress { void update(long done, long total); }

    static final class Release {
        final int code;
        final String name, url, sha, notes;
        final long size;
        Release(int code, String name, String url, String sha, long size, String notes) {
            this.code = code; this.name = name; this.url = url;
            this.sha = sha; this.size = size; this.notes = notes;
        }
        boolean newerThan(int installed) { return code > installed; }
    }

    /** Thrown for anything the user should simply be told about, never for control flow. */
    static final class UpdateException extends IOException {
        UpdateException(String message) { super(message); }
    }

    private static String text(JsonObject o, String key, int max) throws UpdateException {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString())
            throw new UpdateException("清单缺少字段 " + key);
        String s = e.getAsString().trim();
        if (s.isEmpty() || s.length() > max) throw new UpdateException("字段 " + key + " 无效");
        return s;
    }

    private static long number(JsonObject o, String key, long min, long max) throws UpdateException {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber())
            throw new UpdateException("清单缺少字段 " + key);
        long n;
        try { n = e.getAsLong(); } catch (RuntimeException bad) { throw new UpdateException("字段 " + key + " 无效"); }
        if (n < min || n > max) throw new UpdateException("字段 " + key + " 超出范围");
        return n;
    }

    /** Only https URLs on the project's own host are accepted, so a manifest cannot redirect the download. */
    private static String https(String raw) throws UpdateException {
        URI u;
        try { u = new URI(raw); } catch (URISyntaxException bad) { throw new UpdateException("链接格式错误"); }
        if (!"https".equalsIgnoreCase(u.getScheme())) throw new UpdateException("只接受 HTTPS 链接");
        String host = u.getHost();
        if (host == null || !(host.equals("cnb.cool") || host.endsWith(".cnb.cool")))
            throw new UpdateException("更新链接不在 CNB 域名下");
        if (u.getUserInfo() != null || u.getFragment() != null || u.getQuery() != null)
            throw new UpdateException("链接包含多余部分");
        return u.toString();
    }

    static Release parse(String body) throws UpdateException {
        JsonObject o;
        try {
            JsonElement root = JsonParser.parseString(body);
            if (root == null || !root.isJsonObject()) throw new UpdateException("清单不是 JSON 对象");
            o = root.getAsJsonObject();
        } catch (RuntimeException bad) { throw new UpdateException("清单解析失败"); }
        int schema = (int) number(o, "schema", 1, 1);
        if (schema != 1) throw new UpdateException("不支持的清单版本");
        int code = (int) number(o, "versionCode", 1, Integer.MAX_VALUE);
        String name = text(o, "versionName", 40);
        if (!name.matches("[0-9]+([.][0-9]+)*(-[a-z0-9.]+)?")) throw new UpdateException("版本名格式异常");
        String sha = text(o, "sha256", 64).toLowerCase(java.util.Locale.ROOT);
        if (!sha.matches("[0-9a-f]{64}")) throw new UpdateException("sha256 格式错误");
        long size = number(o, "size", 1, APK_LIMIT);
        String notes = o.has("notes") && o.get("notes").isJsonPrimitive() ? o.get("notes").getAsString() : "";
        if (notes.length() > 2000) notes = notes.substring(0, 2000);
        String url = https(text(o, "apk", 500));
        return new Release(code, name, url, sha, size, notes);
    }

    static Release fetch() throws IOException {
        IOException last = new IOException("无法连接更新服务器");
        for (String manifest : MANIFESTS) {
            try { return fetchOne(manifest); }
            catch (IOException e) { last = e; }
        }
        throw last;
    }

    private static Release fetchOne(String manifest) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new URL(https(manifest)).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", USER_AGENT);
            if (c.getResponseCode() != 200) throw new UpdateException("暂未发布更新清单");
            if (c.getContentLengthLong() > META_LIMIT) throw new UpdateException("更新清单过大");
            byte[] raw = read(c.getInputStream(), META_LIMIT);
            return parse(new String(raw, StandardCharsets.UTF_8));
        } finally { c.disconnect(); }
    }

    private static byte[] read(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            if (out.size() + n > limit) throw new UpdateException("内容超出限制");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static String digest(File file) throws IOException {
        MessageDigest md;
        try { md = MessageDigest.getInstance("SHA-256"); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); }
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
        }
        StringBuilder s = new StringBuilder(64);
        for (byte b : md.digest()) s.append(String.format(java.util.Locale.US, "%02x", b));
        return s.toString();
    }

    /** Downloads into a private cache file, verifying length and digest before returning it. */
    static File download(Release release, File dir, Progress progress) throws IOException {
        if (dir == null || !dir.isDirectory() && !dir.mkdirs()) throw new UpdateException("无法创建临时目录");
        File part = new File(dir, "update.part");
        File target = new File(dir, "NagisaFetch-" + release.name + ".apk");
        if (target.isFile() && target.length() == release.size && release.sha.equals(digest(target))) return target;
        if (part.isFile() && !part.delete()) throw new UpdateException("无法清理上一次的临时文件");
        HttpURLConnection raw = (HttpURLConnection) new URL(release.url).openConnection();
        if (!(raw instanceof HttpsURLConnection)) throw new UpdateException("只接受 HTTPS 下载");
        HttpsURLConnection c = (HttpsURLConnection) raw;
        try {
            c.setInstanceFollowRedirects(true);
            c.setUseCaches(false);
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", USER_AGENT);
            if (c.getResponseCode() != 200) throw new UpdateException("安装包尚未上传或不可访问");
            long total = c.getContentLengthLong();
            if (total > APK_LIMIT || total > 0 && total != release.size) throw new UpdateException("安装包大小与清单不一致");
            long done = 0;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) {
                    done += n;
                    if (done > APK_LIMIT) throw new UpdateException("安装包超出大小限制");
                    out.write(buf, 0, n);
                    if (progress != null) progress.update(done, release.size);
                }
            }
            if (done != release.size) throw new UpdateException("下载不完整，请重试");
            if (!release.sha.equals(digest(part))) throw new UpdateException("校验失败，安装包可能被篡改");
            if (target.isFile() && !target.delete()) throw new UpdateException("无法替换旧的安装包");
            if (!part.renameTo(target)) throw new UpdateException("无法保存安装包");
            return target;
        } finally {
            c.disconnect();
            if (part.isFile() && !target.isFile()) part.delete();
        }
    }
}
