package app.phueber.seniorlauncher;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.PowerManager;

/**
 * Automatic updates: once a day, on Wi-Fi (an unmetered network), with enough
 * battery and only while the phone lies unused (Android's idle), so an app is
 * never replaced under the senior's fingers. Charging is not required: the
 * downloads are tiny, and a phone that is rarely charged overnight would never
 * be updated.
 */
public final class UpdateJob extends JobService {
    private static final int ID = 1;
    private static final long DAY_MS = 24 * 60 * 60_000L;

    /** One per run, so a late stop of an old run cannot reach a new one. */
    private volatile boolean[] stopped = new boolean[1];

    /**
     * Makes the job match the setting. The home screen calls it when it
     * starts, which is also after every restart of the phone and update of
     * this app, so the job needs no start-at-boot permission.
     */
    static void sync(Context c) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        if (!new Store(c).autoUpdate()) {
            jobs.cancel(ID);
        } else if (jobs.getPendingJob(ID) == null) {
            jobs.schedule(new JobInfo.Builder(ID, new ComponentName(c, UpdateJob.class))
                    .setPeriodic(DAY_MS)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setRequiresBatteryNotLow(true)
                    .setRequiresDeviceIdle(true)
                    .build());
        }
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        boolean[] stop = stopped = new boolean[1];
        PowerManager power = getSystemService(PowerManager.class);
        Store store = new Store(this);
        Updater.automatic(this, () -> {
            synchronized (stop) {
                return !stop[0] && !power.isInteractive() && store.autoUpdate();
            }
        }, () -> jobFinished(params, false));
        return true;
    }

    /** The phone is in use again or the network is gone: nothing new is started; tomorrow is soon enough. */
    @Override
    public boolean onStopJob(JobParameters params) {
        boolean[] stop = stopped;
        synchronized (stop) {
            stop[0] = true;
        }
        return false;
    }
}
