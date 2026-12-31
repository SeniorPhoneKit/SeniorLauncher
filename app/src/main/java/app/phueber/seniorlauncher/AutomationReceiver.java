package app.phueber.seniorlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Commands from automation apps (Trigly, Tasker, ...), see Automation. It goes
 * through Store exactly like the Settings screen, so LockProvider tells
 * SeniorPhone and SeniorAlert about a lock change and a visible home screen
 * redraws at once.
 *
 * Exported without a permission on purpose: like the lock itself (see Pin,
 * LockProvider), this keeps a curious senior out, not another app. Unlocking
 * still needs the PIN; locking is ignored when already locked, so a sender
 * cannot replace the helper's PIN.
 */
public final class AutomationReceiver extends BroadcastReceiver {
    private static final String TAG = "SeniorLauncher";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        Context app = context.getApplicationContext();
        PendingResult result = goAsync(); // hashing and a disk write, off the main thread
        new Thread(() -> {
            try {
                handle(app, action, intent);
            } catch (RuntimeException e) {
                Log.w(TAG, "automation " + action + " failed", e);
            } finally {
                result.finish();
            }
        }).start();
    }

    private static void handle(Context c, String action, Intent intent) {
        Store store = new Store(c);
        switch (action) {
            case Automation.LOCK: {
                String pin = Automation.lockPin(intent.getStringExtra(Automation.EXTRA_PIN));
                if (pin == null) {
                    Log.w(TAG, "LOCK needs extra pin with 4-8 digits");
                } else if (!store.locked()) {
                    store.lock(pin);
                }
                break;
            }
            case Automation.UNLOCK: {
                String pin = Automation.unlockPin(intent.getStringExtra(Automation.EXTRA_PIN));
                if (pin == null || !store.unlock(pin)) Log.w(TAG, "UNLOCK: missing or wrong pin");
                break;
            }
            case Automation.SET_THEME: {
                Palette.Theme theme = Automation.theme(intent.getStringExtra(Automation.EXTRA_THEME));
                if (theme == null) {
                    Log.w(TAG, "SET_THEME needs extra theme: light, dark, high_contrast or colourful");
                } else {
                    store.setTheme(theme);
                }
                break;
            }
            case Automation.SET_ICONS: {
                IconShape.Style style = Automation.iconStyle(intent.getStringExtra(Automation.EXTRA_STYLE));
                if (style == null) {
                    Log.w(TAG, "SET_ICONS needs extra style: round or designed");
                } else {
                    store.setIconStyle(style);
                }
                break;
            }
            case Automation.MESSAGES_TAP: {
                NoteTap.Choice choice = NoteTap.automation(intent.getStringExtra(Automation.EXTRA_ACTION));
                if (choice == null) {
                    Log.w(TAG, "MESSAGES_TAP needs extra action: open, open_remove or remove");
                } else {
                    store.setNoteTap(choice);
                }
                break;
            }
            case Automation.SET_PAGING: {
                Paging.Mode mode = Paging.automation(intent.getStringExtra(Automation.EXTRA_MODE));
                if (mode == null) {
                    Log.w(TAG, "SET_PAGING needs extra mode: buttons or swipe");
                } else {
                    store.setPaging(mode);
                }
                break;
            }
            case Automation.SET_TOUCH: {
                String ms = intent.getStringExtra(Automation.EXTRA_SHORTEST_PRESS);
                String slide = intent.getStringExtra(Automation.EXTRA_IGNORE_SLIDING);
                Integer hold = Touch.holdExtra(ms);
                Boolean ignore = Touch.onOffExtra(slide);
                String buzz = intent.getStringExtra(Automation.EXTRA_VIBRATE);
                Boolean vibrate = Touch.onOffExtra(buzz);
                if ((ms == null && slide == null && buzz == null) || (ms != null && hold == null)
                        || (slide != null && ignore == null) || (buzz != null && vibrate == null)) {
                    Log.w(TAG, "SET_TOUCH needs extra shortest_press (0 to 1000), ignore_sliding"
                            + " and/or vibrate (on or off)");
                    break;
                }
                Touch.Setting touch = store.touch();
                if (hold != null) touch = touch.withHold(hold);
                if (ignore != null) touch = touch.withSliding(ignore);
                if (vibrate != null) touch = touch.withVibrate(vibrate);
                store.setTouch(touch);
                break;
            }
            default:
                break;
        }
    }
}
