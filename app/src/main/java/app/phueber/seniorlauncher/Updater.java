package app.phueber.seniorlauncher;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.hardware.camera2.CameraManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Finds, downloads, checks and installs updates of the Senior Kit apps for the
 * Updates screen and for UpdateJob. One task at a time, on its own thread; what it knows is kept
 * in memory only, for the screen to draw.
 *
 * The internet is used for nothing else in this app, and only here: GitHub is
 * asked for each app's newest full release, and its APK is downloaded. Nothing
 * about the phone is sent; the User-Agent is fixed because Java's own would
 * name the phone's model.
 */
final class Updater {
    private static final String TAG = "SeniorLauncher";
    private static final int TIMEOUT_MS = 20_000;
    private static final int MAX_ANSWER = 1024 * 1024;
    /** A question from Android left unanswered this long is dropped. */
    private static final long ANSWER_MS = 5 * 60_000L;

    private static final ExecutorService THREAD = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<KitApp, Release> latest = new ConcurrentHashMap<>();
    private static final Map<KitApp, Integer> notes = new ConcurrentHashMap<>();
    private static final Map<Integer, BlockingQueue<Intent>> results = new ConcurrentHashMap<>();
    private static volatile boolean busy;
    /** The visible Updates screen, or null: only it may show Android's question. */
    @SuppressLint("StaticFieldLeak") // cleared in its onStop
    private static volatile UpdatesActivity screen;

    private Updater() {}

    /** Whether it is still fine to go on; asked before every install. */
    interface Go {
        boolean on();
    }

    // ---- What the screen shows ----

    static void attach(UpdatesActivity a) {
        screen = a;
    }

    static void detach(UpdatesActivity a) {
        if (screen == a) screen = null;
    }

    static boolean busy() {
        return busy;
    }

    static Release latest(KitApp app) {
        return latest.get(app);
    }

    /** A string resource saying how it went for this app, or 0. */
    static int note(KitApp app) {
        Integer n = notes.get(app);
        return n == null ? 0 : n;
    }

    private static void note(KitApp app, int res) {
        if (res == 0) notes.remove(app);
        else notes.put(app, res);
        changed();
    }

    private static void changed() {
        MAIN.post(() -> {
            UpdatesActivity a = screen;
            if (a != null) a.render();
        });
    }

    /** The installed version's name, or null when not installed. */
    static String installed(Context c, KitApp app) {
        PackageInfo p = info(c, app);
        return p == null ? null : p.versionName == null ? "?" : p.versionName;
    }

    /** Whether a newer version is known, or the app is missing and could be installed. */
    static boolean offered(Context c, KitApp app) {
        Release r = latest(app);
        if (r == null) return false;
        String have = installed(c, app);
        return have == null || Release.newer(r.version, have);
    }

    // ---- Tasks ----

    static void check(Context c) {
        Context ctx = c.getApplicationContext();
        run(ctx, () -> checkNow(ctx));
    }

    /** Installs these, the helper watching; Android may ask about each. */
    static void install(Context c, List<KitApp> apps) {
        Context ctx = c.getApplicationContext();
        run(ctx, () -> {
            for (KitApp app : KitApp.values()) { // its order: this app last
                if (apps.contains(app)) install(ctx, app, false, () -> !new Store(ctx).locked());
            }
        });
    }

    /**
     * UpdateJob's run: looks for updates and installs those Android does not
     * ask about. Never a missing app, never a question. What is left over
     * waits for the helper (Store.updatesWaiting).
     */
    static void automatic(Context c, Go go, Runnable done) {
        Context ctx = c.getApplicationContext();
        run(ctx, () -> {
            checkNow(ctx);
            remember(ctx); // now, too: updating this app itself ends the run
            for (KitApp app : KitApp.values()) {
                if (!go.on() || installed(ctx, app) == null || !offered(ctx, app)) continue;
                if (UpdateRules.ripe(latest(app).published, System.currentTimeMillis())) {
                    install(ctx, app, true, go);
                } else {
                    note(app, R.string.updates_new);
                }
            }
        });
        THREAD.execute(done);
    }

    private static void run(Context c, Runnable task) {
        THREAD.execute(() -> {
            busy = true;
            changed();
            try {
                task.run();
                remember(c);
            } catch (RuntimeException e) {
                Log.w(TAG, "updates", e);
            } finally {
                busy = false;
                changed();
            }
        });
    }

    private static void checkNow(Context c) {
        for (KitApp app : KitApp.values()) {
            latest.remove(app);
            note(app, checkOne(app));
        }
    }

    private static int checkOne(KitApp app) {
        HttpURLConnection h = null;
        try {
            h = open(app.latestUrl());
            int code = h.getResponseCode();
            if (code == 404) return R.string.updates_no_release;
            if (code == 403 || code == 429) return R.string.updates_rate_limit; // too many questions this hour
            Release r = code == 200 ? Release.parse(app, text(h)) : null;
            if (r == null) return R.string.updates_bad_answer;
            latest.put(app, r);
            return 0;
        } catch (IOException e) {
            Log.w(TAG, "check " + app.repo + ": " + e);
            return R.string.updates_no_network;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /**
     * Keeps the names of the installed apps that still lack an update, for the
     * line in Settings. An app nobody answered for keeps its place in it.
     */
    private static void remember(Context c) {
        Store store = new Store(c);
        List<String> before = java.util.Arrays.asList(store.updatesWaiting().split(","));
        StringBuilder b = new StringBuilder();
        for (KitApp app : KitApp.values()) {
            if (installed(c, app) == null) continue;
            if (latest(app) == null ? !before.contains(app.repo) : !offered(c, app)) continue;
            if (b.length() > 0) b.append(',');
            b.append(app.repo);
        }
        store.setUpdatesWaiting(b.toString());
    }

    /**
     * One app, from the download to Android's answer. automatic: nobody is
     * watching, so only what Android is expected to install without asking.
     */
    private static void install(Context c, KitApp app, boolean automatic, Go go) {
        Release r = latest(app);
        if (r == null) return;
        File apk = new File(new File(c.getCacheDir(), "updates"), app.repo + ".apk");
        int end;
        try {
            end = blocked(c, app);
            if (end == 0 && !go.on()) end = R.string.updates_waiting;
            // Known beforehand to need the helper: not even downloaded.
            if (end == 0 && automatic && !silent(c, app, Integer.MAX_VALUE)) end = R.string.updates_waiting;
            if (end == 0) {
                note(app, R.string.updates_downloading);
                download(r, apk);
                int target = targetOfGenuine(c, app, apk);
                if (automatic && !silent(c, app, target)) end = R.string.updates_waiting;
                // The download took a while: the phone may be in use by now.
                if (end == 0) end = blocked(c, app);
                if (end == 0 && !go.on()) end = R.string.updates_waiting;
            }
            if (end == 0) {
                note(app, R.string.updates_installing);
                end = commit(c, app, apk, automatic);
            }
        } catch (Refused e) {
            Log.w(TAG, "refused " + app.repo + ": " + e.getMessage());
            end = R.string.updates_refused;
        } catch (IOException e) {
            Log.w(TAG, "update " + app.repo + ": " + e);
            end = R.string.updates_no_network;
        } catch (InterruptedException | RuntimeException e) {
            Log.w(TAG, "update " + app.repo, e);
            end = R.string.updates_failed;
        } finally {
            apk.delete();
        }
        note(app, end);
    }

    // ---- GitHub ----

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(TIMEOUT_MS);
        h.setReadTimeout(TIMEOUT_MS);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "SeniorPhoneKit");
        return h;
    }

    private static String text(HttpURLConnection h) throws IOException {
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) {
                if (out.size() + n > MAX_ANSWER) throw new IOException("answer too long");
                out.write(b, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** The file is not what the release says, or not the app it should be. */
    private static final class Refused extends Exception {
        Refused(String message) {
            super(message);
        }
    }

    private static void download(Release r, File to) throws IOException, Refused {
        File dir = to.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("no folder");
        HttpURLConnection h = open(r.url);
        try {
            if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
            // GitHub redirects to its file store; never to an unencrypted address.
            if (!"https".equals(h.getURL().getProtocol())) throw new Refused("not https");
            MessageDigest sha = sha256();
            long size = 0;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(to)) {
                byte[] b = new byte[16384];
                for (int n; (n = in.read(b)) > 0; ) {
                    size += n;
                    if (size > r.size) throw new Refused("longer than announced");
                    sha.update(b, 0, n);
                    out.write(b, 0, n);
                }
            }
            if (size != r.size) throw new IOException("cut off at " + size);
            if (r.sha256 != null && !r.sha256.equals(hex(sha.digest()))) throw new Refused("wrong SHA-256");
        } finally {
            h.disconnect();
        }
    }

    // ---- The APK ----

    /** The APK's target SDK; Refused unless it is a later version of this very app (UpdateRules.accept). */
    @SuppressWarnings("deprecation") // GET_SIGNATURES: the only one before Android 9
    @SuppressLint("PackageManagerGetSignatures") // exactly one signer is accepted, and compared with a pinned key
    private static int targetOfGenuine(Context c, KitApp app, File apk) throws Refused {
        int flags = PackageManager.GET_SIGNATURES;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) flags |= PackageManager.GET_SIGNING_CERTIFICATES;
        PackageInfo p = c.getPackageManager().getPackageArchiveInfo(apk.getPath(), flags);
        if (p == null || p.applicationInfo == null) throw new Refused("not an APK");
        Signature[] signers = p.signatures;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && p.signingInfo != null) {
            signers = p.signingInfo.getApkContentsSigners();
        }
        if (signers == null || signers.length != 1) throw new Refused("not signed by one key");
        PackageInfo have = info(c, app);
        String certificate = hex(sha256().digest(signers[0].toByteArray()));
        if (!UpdateRules.accept(app, p.packageName, certificate, code(p), have == null ? 0 : code(have))) {
            throw new Refused(p.packageName + " " + code(p) + " signed " + certificate);
        }
        return p.applicationInfo.targetSdkVersion;
    }

    private static boolean silent(Context c, KitApp app, int target) {
        PackageManager pm = c.getPackageManager();
        String installer = null, owner = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                InstallSourceInfo s = pm.getInstallSourceInfo(app.pkg);
                installer = s.getInstallingPackageName();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) owner = s.getUpdateOwnerPackageName();
            } catch (PackageManager.NameNotFoundException e) {
                return false;
            }
        }
        return UpdateRules.silent(Build.VERSION.SDK_INT, pm.canRequestPackageInstalls(), app, installer, owner, target);
    }

    private static PackageInfo info(Context c, KitApp app) {
        try {
            return c.getPackageManager().getPackageInfo(app.pkg, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static long code(PackageInfo p) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? p.getLongVersionCode() : p.versionCode;
    }

    // ---- Android's installer ----

    /** Hands the APK to Android and waits for the result; returns the note to show. */
    private static int commit(Context c, KitApp app, File apk, boolean automatic)
            throws IOException, InterruptedException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        // Left over from a run that was cut off (the phone went off, this app was updated).
        for (PackageInstaller.SessionInfo old : installer.getMySessions()) abandon(installer, old.getSessionId());

        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(app.pkg);
        params.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = installer.createSession(params);
        BlockingQueue<Intent> answers = new LinkedBlockingQueue<>();
        results.put(id, answers);
        boolean over = false;
        try {
            try (PackageInstaller.Session s = installer.openSession(id)) {
                try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("apk", 0, apk.length())) {
                    byte[] b = new byte[16384];
                    for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                    s.fsync(out);
                }
                // Mutable: Android adds the result to it. Explicit, to a receiver nobody else can reach.
                int flags = PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0);
                // Foreground: the helper is waiting, and after a restart the other queue is minutes long.
                Intent to = new Intent(c, UpdateResult.class).addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
                s.commit(PendingIntent.getBroadcast(c, id, to, flags).getIntentSender());
            }
            while (true) {
                Intent answer = answer(c, answers);
                if (answer == null) return R.string.updates_not_confirmed;
                int status = answer.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    if (automatic || !ask(c, answer)) return R.string.updates_waiting;
                    continue;
                }
                over = true;
                if (status == PackageInstaller.STATUS_SUCCESS) return R.string.updates_done;
                Log.w(TAG, "install " + app.repo + ": " + status + " "
                        + answer.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
                return status == PackageInstaller.STATUS_FAILURE_ABORTED ? R.string.updates_not_confirmed
                        : R.string.updates_failed;
            }
        } finally {
            results.remove(id);
            if (!over) abandon(installer, id);
        }
    }

    /** Android's next word; null when the question stayed unanswered or the phone was locked under it. */
    private static Intent answer(Context c, BlockingQueue<Intent> answers) throws InterruptedException {
        Store store = new Store(c);
        boolean unlocked = !store.locked();
        long end = SystemClock.elapsedRealtime() + ANSWER_MS;
        while (SystemClock.elapsedRealtime() < end) {
            Intent answer = answers.poll(1, TimeUnit.SECONDS);
            if (answer != null) return answer;
            if (unlocked && store.locked()) { // by automation or SeniorNav's pattern
                MAIN.post(() -> {
                    UpdatesActivity a = screen;
                    if (a != null) a.closeQuestion();
                });
                return null;
            }
        }
        return null;
    }

    private static void abandon(PackageInstaller installer, int id) {
        try {
            installer.abandonSession(id);
        } catch (RuntimeException ignored) {
            // already over
        }
    }

    /** From UpdateResult: what Android says about a session. */
    static void result(Intent i) {
        BlockingQueue<Intent> q = results.get(i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1));
        if (q != null) q.add(i);
    }

    /**
     * Shows Android's question on the Updates screen. Only there and only
     * unlocked: it must never appear in front of the senior. False: not shown.
     */
    @SuppressWarnings("deprecation") // the typed getter is Android 13+
    private static boolean ask(Context c, Intent answer) throws InterruptedException {
        Intent question = answer.getParcelableExtra(Intent.EXTRA_INTENT);
        if (question == null) return false;
        AtomicBoolean shown = new AtomicBoolean();
        CountDownLatch done = new CountDownLatch(1);
        MAIN.post(() -> {
            UpdatesActivity a = screen;
            if (a != null && !a.isFinishing() && !new Store(c).locked()) {
                try {
                    a.startActivity(question);
                    shown.set(true);
                } catch (RuntimeException e) {
                    Log.w(TAG, "install question", e);
                }
            }
            done.countDown();
        });
        done.await();
        return shown.get();
    }

    // ---- The moment ----

    /** The note saying why this app cannot be updated right now, or 0. */
    private static int blocked(Context c, KitApp app) {
        switch (UpdateRules.block(app, moment(c, app))) {
            case CALL: return R.string.updates_during_call;
            case ALARM: return R.string.updates_alarm;
            case LIGHT: return R.string.updates_light_on;
            default: return 0;
        }
    }

    /** All of it readable without a permission. */
    private static UpdateRules.Moment moment(Context c, KitApp app) {
        AudioManager audio = c.getSystemService(AudioManager.class);
        boolean sounding = false;
        for (AudioPlaybackConfiguration p : audio.getActivePlaybackConfigurations()) {
            sounding |= p.getAudioAttributes().getUsage() == AudioAttributes.USAGE_ALARM;
        }
        AlarmManager.AlarmClockInfo next = c.getSystemService(AlarmManager.class).getNextAlarmClock();
        return new UpdateRules.Moment(System.currentTimeMillis(), audio.getMode() != AudioManager.MODE_NORMAL,
                sounding, next == null ? 0 : next.getTriggerTime(), app == KitApp.LIGHT && torchOn(c));
    }

    /** Android tells the torch's state only through a callback, right after registering, once per camera. */
    private static boolean torchOn(Context c) {
        CameraManager cameras = c.getSystemService(CameraManager.class);
        if (cameras == null) return false;
        AtomicBoolean on = new AtomicBoolean();
        CameraManager.TorchCallback cb = new CameraManager.TorchCallback() {
            @Override public void onTorchModeChanged(String id, boolean enabled) {
                if (enabled) on.set(true);
            }
        };
        try {
            cameras.registerTorchCallback(cb, MAIN);
            Thread.sleep(300);
            cameras.unregisterTorchCallback(cb);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            return false; // no camera service: no torch
        }
        return on.get();
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Android has it
        }
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format(java.util.Locale.ROOT, "%02x", x));
        return s.toString();
    }
}
