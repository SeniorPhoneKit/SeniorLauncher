package app.phueber.seniorlauncher;

/**
 * When an app may be updated, whether a downloaded APK is the right one, and
 * whether Android will install it without asking. Pure, unit tested.
 */
final class UpdateRules {
    /** No update of the alarm app this close before an alarm. */
    static final long ALARM_CLEAR_MS = 30 * 60_000L;

    /** An automatic update waits this long after the release. */
    static final long RIPE_MS = 3 * 24 * 60 * 60_000L;

    private UpdateRules() {}

    /** What is going on on the phone right now (read by Updater.moment). */
    static final class Moment {
        final long now;
        /** Ringing, in a call, or an internet call. */
        final boolean call;
        /** Any app is playing an alarm sound. */
        final boolean alarmSounding;
        /** The next alarm-clock alarm of any app, 0 for none. */
        final long nextAlarm;
        final boolean torchOn;

        Moment(long now, boolean call, boolean alarmSounding, long nextAlarm, boolean torchOn) {
            this.now = now;
            this.call = call;
            this.alarmSounding = alarmSounding;
            this.nextAlarm = nextAlarm;
            this.torchOn = torchOn;
        }
    }

    enum Block { NONE, CALL, ALARM, LIGHT }

    /**
     * An update ends the app, so: nothing at all during a call or while an
     * alarm sounds, the alarm app not shortly before an alarm, the flashlight
     * not while the light is on.
     */
    static Block block(KitApp app, Moment m) {
        if (m.call) return Block.CALL;
        if (m.alarmSounding) return Block.ALARM;
        if (app == KitApp.ALERT && m.nextAlarm > 0 && m.nextAlarm - m.now < ALARM_CLEAR_MS) return Block.ALARM;
        if (app == KitApp.LIGHT && m.torchOn) return Block.LIGHT;
        return Block.NONE;
    }

    /**
     * Whether a release is old enough to install unasked. Android cannot go
     * back to an older version, so a bad release needs time to be noticed and
     * taken down first. A date in the future (a wrong clock) is not ripe.
     */
    static boolean ripe(long published, long now) {
        return now - published >= RIPE_MS;
    }

    /** Whether a downloaded APK is a later version of this very app, signed with its release key. */
    static boolean accept(KitApp app, String pkg, String certificate, long versionCode, long installedCode) {
        return app.pkg.equals(pkg) && app.certificate.equals(certificate) && versionCode > installedCode;
    }

    /**
     * Whether Android installs the update without asking, by the conditions of
     * SessionParams.setRequireUserAction. A forecast: Android has the last
     * word, and the caller must cope with a question all the same.
     *
     * allowed: the helper let this app install apps. installer / updateOwner:
     * who installed the app last, and who owns its updates (Android 14+, mostly
     * null). target: the APK's target SDK.
     */
    static boolean silent(int api, boolean allowed, KitApp app, String installer, String updateOwner, int target) {
        if (api < 31 || !allowed || target < minTarget(api)) return false;
        if (app == KitApp.LAUNCHER) return true; // updating itself
        return KitApp.LAUNCHER.pkg.equals(updateOwner != null ? updateOwner : installer);
    }

    /** The lowest target SDK Android still updates silently; it rises with every version. */
    static int minTarget(int api) {
        if (api <= 32) return 29;
        if (api == 33) return 30;
        if (api == 34) return 31;
        return api - 2; // 35: 33, 36: 34, 37: 35; assumed to go on like that
    }
}
