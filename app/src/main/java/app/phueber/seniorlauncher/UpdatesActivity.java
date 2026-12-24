package app.phueber.seniorlauncher;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The helper's Updates screen: every Senior Kit app with its installed and
 * newest version, Check now, Update for one or all, and Install for a missing
 * one, and automatic updates on or off. Nothing is fetched until the helper
 * taps a button or has turned automatic updates on. The work is Updater's; this only draws what it knows, and lends it a
 * place for Android's question.
 */
public final class UpdatesActivity extends HelperActivity {
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        content = Ui.screen(this, getString(R.string.updates_title));
        render();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Updater.attach(this); // while visible, also behind Android's question
    }

    @Override
    protected void onStop() {
        Updater.detach(this);
        super.onStop();
    }

    @Override
    protected void onFront() {
        render(); // "may install" may have changed in the phone's settings
    }

    /** Takes Android's question off the screen: this one comes to the front and, being locked, closes. */
    void closeQuestion() {
        startActivity(new Intent(this, UpdatesActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    void render() {
        if (isFinishing() || isDestroyed()) return;
        content.removeAllViews();
        boolean busy = Updater.busy();

        Button check = Ui.button(this, getString(busy ? R.string.updates_busy : R.string.updates_check), R.color.blue);
        Ui.setEnabled(check, !busy, R.color.blue);
        check.setOnClickListener(v -> {
            if (!closedByLock()) Updater.check(this);
        });
        content.addView(check, Ui.fullWidth(this, 8));

        boolean allowed = getPackageManager().canRequestPackageInstalls();
        List<KitApp> updates = new ArrayList<>();
        for (KitApp app : KitApp.values()) {
            if (Updater.installed(this, app) != null && Updater.offered(this, app)) updates.add(app);
        }
        if (!allowed) {
            Button allow = Ui.button(this, getString(R.string.updates_allow), R.color.green);
            allow.setOnClickListener(v -> openAllow());
            content.addView(allow, Ui.fullWidth(this, 24));
            content.addView(muted(getString(R.string.updates_allow_explain, getString(R.string.app_name))),
                    Ui.fullWidth(this, 8));
        } else if (updates.size() > 1) {
            Button all = Ui.button(this, getString(R.string.updates_all), R.color.green);
            Ui.setEnabled(all, !busy, R.color.green);
            all.setOnClickListener(v -> install(updates));
            content.addView(all, Ui.fullWidth(this, 24));
        }

        for (KitApp app : KitApp.values()) addApp(app, allowed && !busy);

        TextView heading = Ui.bold(this, getString(R.string.updates_auto), Ui.TEXT_BUTTON);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) heading.setAccessibilityHeading(true);
        content.addView(heading, Ui.fullWidth(this, 36));
        boolean auto = store.autoUpdate();
        for (boolean on : new boolean[] {false, true}) {
            String label = getString(on ? R.string.updates_auto_on : R.string.updates_auto_off);
            Button b = on == auto
                    ? Ui.button(this, getString(R.string.settings_colour_chosen, label), R.color.green)
                    : Ui.outlined(this, label);
            b.setSelected(on == auto);
            b.setOnClickListener(v -> {
                if (closedByLock()) return;
                store.setAutoUpdate(on);
                UpdateJob.sync(this);
                render();
            });
            content.addView(b, Ui.fullWidth(this, 8));
        }
        content.addView(muted(getString(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ? R.string.updates_auto_explain : R.string.updates_auto_explain_old)), Ui.fullWidth(this, 8));
        content.addView(muted(getString(R.string.updates_source)), Ui.fullWidth(this, 36));
    }

    private void addApp(KitApp app, boolean enabled) {
        String have = Updater.installed(this, app);
        Release r = Updater.latest(app);
        boolean offered = Updater.offered(this, app);
        TextView name = Ui.bold(this, app.repo, Ui.TEXT_BUTTON);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) name.setAccessibilityHeading(true);
        content.addView(name, Ui.fullWidth(this, 28));

        String line = have == null ? getString(R.string.updates_missing) : getString(R.string.updates_installed, have);
        if (offered) line += "\n" + getString(R.string.updates_available, r.version);
        else if (r != null) line += "\n" + getString(R.string.updates_current);
        content.addView(Ui.text(this, line, Ui.TEXT_BODY), Ui.fullWidth(this, 4));

        int note = Updater.note(app);
        if (note != 0) {
            TextView t = Ui.bold(this, getString(note), Ui.TEXT_BODY);
            t.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
            content.addView(t, Ui.fullWidth(this, 4));
        }
        if (offered) {
            Button b = Ui.button(this, getString(have == null ? R.string.updates_install : R.string.updates_update),
                    R.color.green);
            b.setContentDescription(b.getText() + " " + app.repo);
            Ui.setEnabled(b, enabled, R.color.green);
            b.setOnClickListener(v -> install(Collections.singletonList(app)));
            content.addView(b, Ui.fullWidth(this, 8));
        }
    }

    private void install(List<KitApp> apps) {
        if (!closedByLock()) Updater.install(this, apps);
    }

    private TextView muted(CharSequence s) {
        TextView t = Ui.text(this, s, Ui.TEXT_BODY);
        t.setTextColor(Ui.color(this, R.color.text_muted));
        return t;
    }

    /** Android's page for "may this app install apps"; the general settings where it is missing. */
    private void openAllow() {
        if (closedByLock()) return;
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (RuntimeException ignored) {
                // nothing left to open
            }
        }
    }
}
