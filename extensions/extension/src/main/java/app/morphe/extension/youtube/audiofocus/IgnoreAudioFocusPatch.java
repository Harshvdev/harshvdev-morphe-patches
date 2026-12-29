package app.morphe.extension.youtube.audiofocus;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;
import android.preference.SwitchPreference;
import java.lang.reflect.Method;

@SuppressWarnings({"unused", "deprecation"})
public final class IgnoreAudioFocusPatch {
    private static final String PREF_FILE = "morphe_ignore_audio_focus";
    private static final String PREF_KEY = "morphe_ignore_audio_focus_enabled";
    private static final boolean DEFAULT_ENABLED = false;

    private static volatile boolean initialized = false;
    private static volatile boolean enabled = DEFAULT_ENABLED;

    private IgnoreAudioFocusPatch() {
    }

    /**
     * Called from YouTube's PlaybackAudioManager hooks.
     */
    public static boolean shouldIgnoreAudioFocus() {
        if (!initialized) {
            initFromContext();
        }
        return enabled;
    }

    private static void initFromContext() {
        // Prefer Morphe's own Utils.getContext() to avoid Android hidden-API restrictions.
        try {
            Class<?> utils = Class.forName("app.morphe.extension.shared.Utils");
            Method getContext = utils.getDeclaredMethod("getContext");
            Object ctx = getContext.invoke(null);
            if (ctx instanceof Context) {
                loadFromContext((Context) ctx);
                return;
            }
        } catch (Throwable ignored) {
        }

        // Fallback if Morphe's Utils class isn't present.
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Method currentApp = activityThread.getDeclaredMethod("currentApplication");
            Object app = currentApp.invoke(null);
            if (app instanceof Application) {
                loadFromContext((Application) app);
            }
        } catch (Throwable ignored) {
            // Keep default value if application context isn't ready yet.
        }
    }

    private static synchronized void loadFromContext(Context context) {
        if (initialized || context == null) {
            return;
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        enabled = prefs.getBoolean(PREF_KEY, DEFAULT_ENABLED);
        initialized = true;
    }

    private static void saveEnabled(Context appContext, boolean value) {
        enabled = value;
        initialized = true;
        appContext.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_KEY, value)
                .apply();
    }

    /**
     * Injects a toggleable SwitchPreference into Morphe's YouTube settings screen.
     */
    public static void injectPreference(PreferenceFragment fragment) {
        try {
            if (fragment == null) {
                return;
            }
            Activity activity = fragment.getActivity();
            if (activity == null) {
                return;
            }
            final Context appContext = activity.getApplicationContext();
            loadFromContext(appContext);

            PreferenceScreen root = fragment.getPreferenceScreen();
            if (root == null || root.findPreference(PREF_KEY) != null) {
                return;
            }

            SwitchPreference toggle = new SwitchPreference(activity);
            toggle.setKey(PREF_KEY);
            toggle.setTitle("Ignore audio focus");
            toggle.setSummary("Keep playing alongside audio recording apps like Dolby On");
            toggle.setPersistent(false);
            toggle.setChecked(enabled);
            toggle.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
                @Override
                public boolean onPreferenceChange(Preference preference, Object newValue) {
                    if (newValue instanceof Boolean) {
                        saveEnabled(appContext, (Boolean) newValue);
                    }
                    return true;
                }
            });

            PreferenceGroup target = findPlayerGroup(root);
            target.addPreference(toggle);
        } catch (Throwable ignored) {
            // Never crash Morphe settings if the preference hierarchy changes.
        }
    }

    private static PreferenceGroup findPlayerGroup(PreferenceScreen root) {
        String[] candidates = {
                "morphe_player_screen_sort_by_title",
                "morphe_settings_group_playback",
                "morphe_settings_screen_player",
                "morphe_player"
        };
        for (String key : candidates) {
            Preference pref = root.findPreference(key);
            if (pref instanceof PreferenceGroup) {
                return (PreferenceGroup) pref;
            }
        }
        return root;
    }
}
