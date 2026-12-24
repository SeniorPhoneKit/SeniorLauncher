package app.phueber.seniorlauncher;

import android.content.Context;

/** The helper's touch setting for TouchGuard. This app owns it: it is in the Store. */
final class TouchSetting {
    private TouchSetting() {}

    static Touch.Setting now(Context c) {
        return new Store(c).touch();
    }
}
