package app.phueber.seniorlauncher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdateRulesTest {
    private static final long NOW = 1_000_000_000L;
    private static final String ME = "app.phueber.seniorlauncher";

    private static UpdateRules.Block block(KitApp a, boolean call, boolean sounding, long next, boolean torch) {
        return UpdateRules.block(a, new UpdateRules.Moment(NOW, call, sounding, next, torch));
    }

    @Test public void aQuietPhoneBlocksNothing() {
        for (KitApp a : KitApp.values()) assertEquals(UpdateRules.Block.NONE, block(a, false, false, 0, false));
    }

    @Test public void aCallOrASoundingAlarmBlocksEverything() {
        for (KitApp a : KitApp.values()) {
            assertEquals(UpdateRules.Block.CALL, block(a, true, false, 0, false));
            assertEquals(UpdateRules.Block.ALARM, block(a, false, true, 0, false));
        }
    }

    @Test public void theAlarmAppWaitsBeforeAnAlarm() {
        long limit = UpdateRules.ALARM_CLEAR_MS;
        assertEquals(UpdateRules.Block.ALARM, block(KitApp.ALERT, false, false, NOW + limit - 1, false));
        assertEquals(UpdateRules.Block.ALARM, block(KitApp.ALERT, false, false, NOW - 1, false)); // due this moment
        assertEquals(UpdateRules.Block.NONE, block(KitApp.ALERT, false, false, NOW + limit, false));
        assertEquals(UpdateRules.Block.NONE, block(KitApp.PHONE, false, false, NOW + 1000, false));
    }

    @Test public void theFlashlightWaitsWhileOn() {
        assertEquals(UpdateRules.Block.LIGHT, block(KitApp.LIGHT, false, false, 0, true));
        assertEquals(UpdateRules.Block.NONE, block(KitApp.PHONE, false, false, 0, true));
    }

    @Test public void aFreshReleaseIsNotInstalledUnasked() {
        assertFalse(UpdateRules.ripe(NOW, NOW));
        assertFalse(UpdateRules.ripe(NOW, NOW + UpdateRules.RIPE_MS - 1));
        assertTrue(UpdateRules.ripe(NOW, NOW + UpdateRules.RIPE_MS));
        assertFalse("wrong clock", UpdateRules.ripe(NOW + 1000, NOW));
    }

    @Test public void onlyTheRightApkIsAccepted() {
        KitApp a = KitApp.PHONE;
        assertTrue(UpdateRules.accept(a, a.pkg, a.certificate, 5, 4));
        assertTrue("not installed", UpdateRules.accept(a, a.pkg, a.certificate, 1, 0));
        assertFalse("same", UpdateRules.accept(a, a.pkg, a.certificate, 4, 4));
        assertFalse("older", UpdateRules.accept(a, a.pkg, a.certificate, 3, 4));
        assertFalse(UpdateRules.accept(a, KitApp.ALERT.pkg, a.certificate, 5, 4));
        assertFalse(UpdateRules.accept(a, a.pkg, KitApp.ALERT.certificate, 5, 4));
        assertFalse(UpdateRules.accept(a, a.pkg, null, 5, 4));
        assertFalse(UpdateRules.accept(a, null, a.certificate, 5, 4));
    }

    @Test public void silentOnlyForWhatWeInstalled() {
        assertTrue(UpdateRules.silent(31, true, KitApp.PHONE, ME, null, 35));
        assertFalse(UpdateRules.silent(31, true, KitApp.PHONE, "com.android.chrome", null, 35));
        assertFalse(UpdateRules.silent(31, true, KitApp.PHONE, null, null, 35));
        assertTrue("itself", UpdateRules.silent(31, true, KitApp.LAUNCHER, null, null, 35));
    }

    @Test public void theUpdateOwnerDecidesWhenThereIsOne() {
        assertFalse(UpdateRules.silent(34, true, KitApp.PHONE, ME, "com.store", 35));
        assertTrue(UpdateRules.silent(34, true, KitApp.PHONE, "com.store", ME, 35));
    }

    @Test public void neverBeforeAndroid12OrWithoutPermission() {
        assertFalse(UpdateRules.silent(30, true, KitApp.LAUNCHER, ME, null, 35));
        assertFalse(UpdateRules.silent(35, false, KitApp.LAUNCHER, ME, null, 35));
    }

    @Test public void theTargetSdkFloorRises() {
        int[][] documented = {{31, 29}, {32, 29}, {33, 30}, {34, 31}, {35, 33}, {36, 34}, {37, 35}};
        for (int[] d : documented) assertEquals(d[1], UpdateRules.minTarget(d[0]));
        assertFalse(UpdateRules.silent(37, true, KitApp.PHONE, ME, null, 34));
    }
}
