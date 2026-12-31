package app.phueber.seniorlauncher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * Tells the other Senior apps (SeniorPhone, SeniorAlert, SeniorNav) whether the
 * helper locked the home screen, so the whole phone is locked at once instead
 * of app by app, and lets them lift the lock with its PIN, so the helper can
 * unlock right where they are instead of going back to the home screen.
 *
 * SeniorNav alone may also lock (with the stored PIN) and unlock without the
 * PIN: its volume-button pattern, set up by the helper, stands in for the PIN
 * (see NavLock; a check of the calling package, not security). Nothing else
 * can be written: no other app can lock, or unlock without the PIN. The state is not secret (anyone looking at the screen sees the
 * padlock), so no permission guards it; separate per-app signing keys would
 * rule out a signature permission anyway. Like the PIN itself (see Pin), this
 * keeps a curious senior out, not a malicious app.
 *
 * content://app.phueber.seniorlauncher.lock/state -> one row, columns "locked"
 * (0/1, first, as older readers expect) and "has_pin" (0/1: a PIN is stored,
 * so the lock is in use even while unlocked). Newer versions add which touches
 * count as a tap, for all Senior apps alike (Touch.Setting); readers look these
 * up by name: "touch_ignore_sliding" (0/1, 1 also whenever a shortest press is
 * set), "touch_hold_ms" (0 to 1000) and "touch_vibrate" (0/1: vibrate for
 * every press that counts), and "theme", the colours (the name of a
 * Palette.Theme), which SeniorPhone takes over.
 * Observers of that uri are notified on every change.
 * call(STATE, "unlock", pin, null) -> Bundle with boolean "unlocked".
 * call(STATE, "nav_lock" / "nav_unlock", null, null), SeniorNav only ->
 * Bundle with boolean "locked" (the state afterwards) and, when refused,
 * string "error": "no_pin" (nav_lock without a stored PIN) or "not_allowed".
 */
public final class LockProvider extends ContentProvider {
    public static final String AUTHORITY = "app.phueber.seniorlauncher.lock";
    public static final Uri STATE = Uri.parse("content://" + AUTHORITY + "/state");
    public static final String COLUMN_LOCKED = "locked";
    public static final String COLUMN_HAS_PIN = "has_pin";
    public static final String COLUMN_TOUCH_SLIDING = "touch_ignore_sliding";
    public static final String COLUMN_TOUCH_HOLD = "touch_hold_ms";
    public static final String COLUMN_TOUCH_VIBRATE = "touch_vibrate";
    public static final String COLUMN_THEME = "theme";
    public static final String METHOD_UNLOCK = "unlock";
    public static final String METHOD_NAV_LOCK = "nav_lock";
    public static final String METHOD_NAV_UNLOCK = "nav_unlock";
    public static final String EXTRA_UNLOCKED = "unlocked";
    public static final String EXTRA_LOCKED = "locked";
    public static final String EXTRA_ERROR = "error";

    @Override public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        Context c = getContext();
        MatrixCursor cursor = new MatrixCursor(new String[] {COLUMN_LOCKED, COLUMN_HAS_PIN,
                COLUMN_TOUCH_SLIDING, COLUMN_TOUCH_HOLD, COLUMN_TOUCH_VIBRATE, COLUMN_THEME});
        Store store = c == null ? null : new Store(c);
        Touch.Setting touch = store == null ? Touch.Setting.NORMAL : store.touch();
        cursor.addRow(new Object[] {
                store != null && store.locked() ? 1 : 0,
                store != null && store.hasPin() ? 1 : 0,
                touch.ignoresSliding() ? 1 : 0, touch.holdMs, touch.vibrate ? 1 : 0,
                (store == null ? Palette.Theme.LIGHT : store.theme()).name()});
        return cursor;
    }

    /**
     * "unlock": unlocks if arg is the PIN. "nav_lock" / "nav_unlock": SeniorNav's
     * pattern locks with the stored PIN or unlocks without it. Any other method
     * is refused.
     */
    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context c = getContext();
        Bundle out = new Bundle();
        if (METHOD_UNLOCK.equals(method)) {
            out.putBoolean(EXTRA_UNLOCKED, c != null && arg != null && new Store(c).unlock(arg));
            return out;
        }
        boolean lock = METHOD_NAV_LOCK.equals(method);
        if (!lock && !METHOD_NAV_UNLOCK.equals(method)) throw new UnsupportedOperationException(method);
        if (c == null) throw new IllegalStateException("not attached");
        Store store = new Store(c);
        NavLock.Result r = lock
                ? NavLock.lock(getCallingPackage(), store.hasPin())
                : NavLock.unlock(getCallingPackage());
        if (r == NavLock.Result.OK) {
            if (lock) store.relock();
            else store.unlockWithoutPin();
        } else {
            out.putString(EXTRA_ERROR, r.error);
        }
        out.putBoolean(EXTRA_LOCKED, store.locked());
        return out;
    }

    /** Called by Store whenever the lock, the touch setting or the colours change. */
    static void notifyChanged(Context c) {
        try {
            c.getContentResolver().notifyChange(STATE, null);
        } catch (RuntimeException ignored) {
            // nobody listening is fine
        }
    }

    @Override public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd.app.phueber.seniorlauncher.lock";
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException("read-only");
    }
}
