package app.phueber.seniorlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Right after this app was updated. While a home app is being replaced, Android
 * shows another one (the maker's) and leaves it there, so the senior would wake
 * the phone to a strange home screen until they press Home. This brings ours
 * back; Android lets the chosen home app do that from the background. Not when
 * another home app is chosen.
 */
public final class Replaced extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
        UpdateJob.sync(context);
        if (!SettingsActivity.isDefaultHome(context)) return;
        try {
            context.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setPackage(context.getPackageName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Log.w("SeniorLauncher", "home after update", e);
        }
    }
}
