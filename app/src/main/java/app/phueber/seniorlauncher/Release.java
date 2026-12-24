package app.phueber.seniorlauncher;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;

/**
 * One full release of a Senior Kit app, as GitHub describes it. Pure, unit
 * tested. Strict: anything unexpected is no release at all, because what comes
 * out of here is downloaded and installed.
 */
final class Release {
    /** The kit's APKs are far below 1 MB; more than this is not one of them. */
    static final long MAX_APK = 50L * 1024 * 1024;

    final String version;
    final String url;
    final long size;
    /** Lower-case hex, or null when GitHub gave none. */
    final String sha256;
    /** When it was published. */
    final long published;

    private Release(String version, String url, long size, String sha256, long published) {
        this.version = version;
        this.url = url;
        this.size = size;
        this.sha256 = sha256;
        this.published = published;
    }

    /** The release in GitHub's answer, or null if it is not a full release of this app with its APK. */
    static Release parse(KitApp app, String json) {
        try {
            Map<String, Object> r = Backup.object(Json.parse(json), "release");
            if (!Boolean.FALSE.equals(r.get("draft")) || !Boolean.FALSE.equals(r.get("prerelease"))) return null;
            String tag = Backup.string(r, "tag_name", "");
            if (!tag.startsWith("v") || parts(tag.substring(1)) == null) return null;
            String version = tag.substring(1);
            String name = app.repo + "-" + version + ".apk";
            String url = "https://github.com/SeniorPhoneKit/" + app.repo + "/releases/download/" + tag + "/" + name;
            long published = Instant.parse(Backup.string(r, "published_at", "")).toEpochMilli();
            for (Object o : Backup.list(r, "assets")) {
                Map<String, Object> a = Backup.object(o, "asset");
                if (!name.equals(a.get("name"))) continue;
                long size = Backup.number(a, "size", 0);
                if (!"uploaded".equals(a.get("state")) || !url.equals(a.get("browser_download_url"))
                        || size <= 0 || size > MAX_APK) {
                    return null;
                }
                String digest = Backup.string(a, "digest", null);
                if (digest != null) {
                    if (!digest.matches("sha256:[0-9a-f]{64}")) return null;
                    digest = digest.substring("sha256:".length());
                }
                return new Release(version, url, size, digest, published);
            }
            return null;
        } catch (Json.Malformed | Backup.Failure | DateTimeParseException e) {
            return null;
        }
    }

    /** Whether version a is later than b, number by number (0.0.10 after 0.0.9). False if either is unreadable. */
    static boolean newer(String a, String b) {
        int[] x = parts(a), y = parts(b);
        if (x == null || y == null) return false;
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int l = i < x.length ? x[i] : 0, r = i < y.length ? y[i] : 0;
            if (l != r) return l > r;
        }
        return false;
    }

    private static int[] parts(String version) {
        if (version == null || !version.matches("[0-9]{1,6}(\\.[0-9]{1,6}){1,3}")) return null;
        String[] s = version.split("\\.");
        int[] n = new int[s.length];
        for (int i = 0; i < s.length; i++) n[i] = Integer.parseInt(s[i]);
        return n;
    }
}
