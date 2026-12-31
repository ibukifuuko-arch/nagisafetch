package cool.ibukifuuko.nagisafetch;

/** Strict manifest parsing: only the project host, only https, only sane version fields. */
public final class UpdateTest {
    static int n;
    static void ok(boolean c) { if (!c) throw new AssertionError("check " + n); n++; }
    static String good(String over) {
        return "{\"schema\":1,\"versionCode\":22,\"versionName\":\"0.9.2-beta4\","
                + "\"apk\":\"https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/android/releases/apk/NagisaFetch.apk\","
                + "\"sha256\":\"" + "a".repeat(64) + "\",\"size\":4096,\"notes\":\"测试\"}" + over;
    }
    static boolean rejects(String body) {
        try { UpdateChecker.parse(body); return false; }
        catch (Exception e) { return true; }
    }
    public static void main(String[] args) throws Exception {
        UpdateChecker.Release r = UpdateChecker.parse(good(""));
        ok(r.code == 22 && r.name.equals("0.9.2-beta4"));
        ok(r.sha.length() == 64 && r.size == 4096);
        ok(r.newerThan(21) && !r.newerThan(22) && !r.newerThan(30));
        ok(rejects(""));
        ok(rejects("[]"));
        ok(rejects("null"));
        ok(rejects(good("").replace("\"0.9.2-beta4\"", "\"\"")));
        ok(rejects(good("").replace("\"versionCode\":22", "\"versionCode\":0")));
        ok(rejects(good("").replace("\"versionCode\":22", "\"versionCode\":-3")));
        ok(rejects(good("").replace("\"0.9.2-beta4\"", "\"\"")));
        ok(rejects(good("").replace("\"0.9.2-beta4\"", "\"\"")));
        ok(rejects(good("").replace("\"apk\":\"https://cnb.cool", "\"apk\":\"http://cnb.cool")));
        ok(rejects(good("").replace("https://cnb.cool/", "https://evil.example/")));
        ok(rejects(good("").replace("\"size\":4096", "\"size\":0")));
        ok(rejects(good("").replace("\"size\":4096", "\"size\":999999999")));
        ok(rejects(good("").replace("\"" + "a".repeat(64) + "\"", "\"xyz\"")));
        ok(rejects(good("").replace("\"sha256\"", "\"hash\"")));
        ok(rejects(good("").replace("\"versionCode\":22", "\"versionCode\":\"22\"")));
        // Query strings, fragments and userinfo are refused; plain bucket paths are fine.
        ok(rejects(good("").replace("apk/NagisaFetch.apk", "apk/NagisaFetch.apk?token=x")));
        ok(rejects(good("").replace("https://cnb.cool/", "https://user:pw@cnb.cool/")));
        ok(!rejects(good("").replace("https://cnb.cool/", "https://raw.cnb.cool/")));
        // A newer manifest than the installed build must still parse when notes are absent.
        String noNotes = good("").replace(",\"notes\":\"测试\"", "");
        ok(UpdateChecker.parse(noNotes).notes.isEmpty());
        System.out.println("UPDATE_OK checks=" + n);
    }
}
