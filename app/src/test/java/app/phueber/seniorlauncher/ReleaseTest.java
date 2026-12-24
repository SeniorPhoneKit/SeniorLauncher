package app.phueber.seniorlauncher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReleaseTest {
    private static final String HEX = "67c7f90ca8be6a98d8d0bb3d378d17bdc9e1ececb1e025cb2c34ce6185e03ed8";
    /** GitHub's answer, cut to what matters plus some fields we ignore. */
    private static final String GOOD = "{\"id\":455553787,\"author\":{\"login\":\"x\"},\"tag_name\":\"v0.0.3\",\"published_at\":\"2026-11-23T14:41:43Z\","
            + "\"draft\":false,\"immutable\":false,\"prerelease\":false,\"assets\":["
            + "{\"name\":\"notes.txt\",\"size\":5},"
            + "{\"name\":\"SeniorLight-0.0.3.apk\",\"state\":\"uploaded\",\"size\":21936,\"digest\":\"sha256:" + HEX
            + "\",\"browser_download_url\":\"https://github.com/SeniorPhoneKit/SeniorLight/releases/download/v0.0.3/SeniorLight-0.0.3.apk\"}]}";

    private static Release light(String json) {
        return Release.parse(KitApp.LIGHT, json);
    }

    @Test public void readsAFullRelease() {
        Release r = light(GOOD);
        assertEquals("0.0.3", r.version);
        assertEquals(21936, r.size);
        assertEquals(HEX, r.sha256);
        assertEquals(1795444903000L, r.published);
        assertTrue(r.url.endsWith("/v0.0.3/SeniorLight-0.0.3.apk"));
    }

    @Test public void theDigestMayBeMissingButNotStrange() {
        assertNull(light(GOOD.replace("\"digest\":\"sha256:" + HEX + "\",", "")).sha256);
        assertNull(light(GOOD.replace("sha256:", "md5:")));
    }

    @Test public void draftsAndPreReleasesAreNone() {
        assertNull(light(GOOD.replace("\"draft\":false", "\"draft\":true")));
        assertNull(light(GOOD.replace("\"prerelease\":false", "\"prerelease\":true")));
        assertNull(light(GOOD.replace("\"prerelease\":false,", ""))); // not said: not trusted
    }

    @Test public void anotherAppsReleaseIsNone() {
        assertNull(Release.parse(KitApp.PHONE, GOOD));
    }

    @Test public void onlyOurOwnDownloadAddress() {
        assertNull(light(GOOD.replace("https://github.com/SeniorPhoneKit", "https://github.com/Somebody")));
        assertNull(light(GOOD.replace("https://github.com", "http://github.com")));
    }

    @Test public void sizesAndStatesMustMakeSense() {
        assertNull(light(GOOD.replace("21936", "0")));
        assertNull(light(GOOD.replace("21936", "99999999999")));
        assertNull(light(GOOD.replace("\"uploaded\"", "\"starter\"")));
    }

    @Test public void malformedAnswersAreNone() {
        for (String s : new String[] {GOOD.replace("2026-11-23T", "yesterday"), null, "", "<html>", "[]", "{}", "{\"message\":\"API rate limit exceeded\"}",
                GOOD.replace("v0.0.3\",", "nightly\","), GOOD.replace("\"assets\":[", "\"assets\":7,\"x\":["),
                GOOD.substring(0, 200)}) {
            assertNull(s, light(s));
        }
    }

    @Test public void versionsCompareByNumber() {
        assertTrue(Release.newer("0.0.10", "0.0.9"));
        assertTrue(Release.newer("0.1.0", "0.0.9"));
        assertTrue(Release.newer("1.0", "0.9.9"));
        assertFalse(Release.newer("0.0.4", "0.0.4"));
        assertFalse(Release.newer("1.0", "1.0.0"));
        assertFalse(Release.newer("0.0.3", "0.0.4")); // a pre-release is installed
        assertFalse(Release.newer("0.0.4", "weird"));
        assertFalse(Release.newer("0.0.4", null));
    }

    @Test public void everyAppIsPinnedAndTheLauncherComesLast() {
        for (KitApp a : KitApp.values()) assertTrue(a.name(), a.certificate.matches("[0-9a-f]{64}"));
        assertEquals("app.phueber.seniorphone", KitApp.PHONE.pkg);
        assertEquals(KitApp.LAUNCHER, KitApp.values()[KitApp.values().length - 1]);
    }
}
