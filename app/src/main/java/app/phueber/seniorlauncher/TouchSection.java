package app.phueber.seniorlauncher;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;

/**
 * Settings → Touch: ignore sliding fingers, the shortest press, vibrate, and a field
 * to try it (TouchTrial). Changes show in place, without rebuilding the screen,
 * so the helper can tap + several times and try in between. Everything here
 * takes a normal tap, so no setting can lock the helper out of changing it.
 */
final class TouchSection extends LinearLayout {
    private final Store store;
    /** Closes the screen when locked meanwhile; then nothing may change. */
    private final BooleanSupplier closed;
    private final LinearLayout sliding, vibrate;
    private final TextView hold;
    private final Button shorter, longer;
    private final TouchTrial trial;

    // Android keeps only a weak reference to it: a field.
    private final SharedPreferences.OnSharedPreferenceChangeListener watch = (p, key) -> render();

    TouchSection(Activity a, Store store, BooleanSupplier closed) {
        super(a);
        this.store = store;
        this.closed = closed;
        setOrientation(VERTICAL);
        TouchGuard.rule(this, Touch.Rule.ALWAYS);

        TextView title = Ui.bold(a, a.getString(R.string.settings_touch), Ui.TEXT_BUTTON);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) title.setAccessibilityHeading(true);
        addView(title, Ui.fullWidth(a, 0));
        addView(muted(R.string.settings_touch_explain), Ui.fullWidth(a, 8));

        addView(Ui.text(a, a.getString(R.string.touch_sliding), Ui.TEXT_BODY), Ui.fullWidth(a, 16));
        sliding = new LinearLayout(a);
        sliding.setOrientation(VERTICAL);
        addView(sliding, Ui.fullWidth(a, 0));

        hold = Ui.text(a, "", Ui.TEXT_BODY);
        hold.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(hold, Ui.fullWidth(a, 24));
        shorter = Ui.outlined(a, a.getString(R.string.touch_shorter));
        longer = Ui.outlined(a, a.getString(R.string.touch_longer));
        shorter.setOnClickListener(v -> change(store.touch().step(false)));
        longer.setOnClickListener(v -> change(store.touch().step(true)));
        LinearLayout row = new LinearLayout(a);
        LayoutParams left = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        left.setMarginEnd(Ui.dp(a, 12));
        row.addView(shorter, left);
        row.addView(longer, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        addView(row, Ui.fullWidth(a, 8));

        addView(Ui.text(a, a.getString(R.string.touch_vibrate), Ui.TEXT_BODY), Ui.fullWidth(a, 24));
        addView(muted(R.string.touch_vibrate_explain), Ui.fullWidth(a, 8));
        vibrate = new LinearLayout(a);
        vibrate.setOrientation(VERTICAL);
        addView(vibrate, Ui.fullWidth(a, 0));

        trial = new TouchTrial(a, store::touch);
        trial.setTextSize(Ui.TEXT_BODY);
        trial.setTextColor(Ui.color(a, R.color.text_black));
        trial.setGravity(Gravity.CENTER);
        trial.setMinHeight(Ui.dp(a, 120));
        int p = Ui.dp(a, 12);
        trial.setPadding(p, p, p, p);
        trial.setBackground(Ui.ripple(a, R.color.press_dark, Ui.color(a, R.color.card),
                Ui.color(a, R.color.card_border), 24));
        addView(trial, Ui.fullWidth(a, 16));
        render();
    }

    private TextView muted(int text) {
        TextView t = Ui.text(getContext(), getContext().getString(text), Ui.TEXT_BODY);
        t.setTextColor(Ui.color(getContext(), R.color.text_muted));
        return t;
    }

    private void change(Touch.Setting s) {
        if (closed.getAsBoolean() || s.equals(store.touch())) return;
        store.setTouch(s);
        render();
    }

    private void render() {
        Touch.Setting s = store.touch();
        sliding.removeAllViews();
        if (s.holdMs > 0) {
            // Part of a shortest press; a switch here would say something else.
            sliding.addView(muted(R.string.touch_sliding_included), Ui.fullWidth(getContext(), 8));
        } else {
            sliding.addView(choice(false, s.slidingChoice(), Touch.Setting::withSliding), Ui.fullWidth(getContext(), 8));
            sliding.addView(choice(true, s.slidingChoice(), Touch.Setting::withSliding), Ui.fullWidth(getContext(), 8));
        }
        hold.setText(s.holdMs == 0 ? getContext().getString(R.string.touch_hold_none)
                : getContext().getString(R.string.touch_hold, s.holdMs));
        vibrate.removeAllViews();
        vibrate.addView(choice(false, s.vibrate, Touch.Setting::withVibrate), Ui.fullWidth(getContext(), 8));
        vibrate.addView(choice(true, s.vibrate, Touch.Setting::withVibrate), Ui.fullWidth(getContext(), 8));
        enable(shorter, s.holdMs > 0);
        enable(longer, s.holdMs < Touch.MAX_HOLD_MS);
        trial.refresh();
    }

    /** The On or the Off button of a switch that is now {@code chosen}. */
    private Button choice(boolean on, boolean chosen, BiFunction<Touch.Setting, Boolean, Touch.Setting> with) {
        String name = getContext().getString(on ? R.string.touch_on : R.string.touch_off);
        boolean now = chosen == on;
        Button b = now
                ? Ui.button(getContext(), getContext().getString(R.string.settings_colour_chosen, name), R.color.green)
                : Ui.outlined(getContext(), name);
        b.setSelected(now);
        b.setOnClickListener(v -> change(with.apply(store.touch(), on)));
        return b;
    }

    private static void enable(Button b, boolean on) {
        b.setEnabled(on);
        b.setAlpha(on ? 1f : 0.4f);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        store.watch(watch); // changed by automation or a restore meanwhile
        render();
    }

    @Override protected void onDetachedFromWindow() {
        store.unwatch(watch);
        super.onDetachedFromWindow();
    }
}
