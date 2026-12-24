package app.phueber.seniorlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Receives Android's word on an install and passes it to the waiting Updater. Not exported. */
public final class UpdateResult extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Updater.result(intent);
    }
}
