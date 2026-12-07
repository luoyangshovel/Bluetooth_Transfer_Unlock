package app.bluetoothtransferunlock.core;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * Hook-side view of the settings. Reads the same RemotePreferences group the
 * settings app writes into - the framework mirrors it into every hooked process
 * read-only, so a toggle flipped in the UI is visible here without restarting the
 * Bluetooth process. If the group cannot be read (framework without remote
 * capability), every read answers the default (off) and the module behaves as if
 * it were freshly installed - never as if every feature were on.
 */
public final class HookPrefs {

    /** Group handle from {@code XposedInterface#getRemotePreferences(String)}. */
    @NonNull
    private final SharedPreferences prefs;

    public HookPrefs(@NonNull SharedPreferences prefs) {
        this.prefs = prefs;
    }

    public boolean receiveUnlock() {
        return read(FeaturePrefs.KEY_RECEIVE);
    }

    public boolean sendUnlock() {
        return read(FeaturePrefs.KEY_SEND);
    }

    public boolean discoverableUnlock() {
        return read(FeaturePrefs.KEY_DISCOVERABLE);
    }

    public boolean shareSheetRow() {
        return read(FeaturePrefs.KEY_SHARE_SHEET);
    }

    private boolean read(@NonNull String key) {
        try {
            return prefs.getBoolean(key, FeaturePrefs.defaultEnabled());
        } catch (Throwable t) {
            return FeaturePrefs.defaultEnabled();
        }
    }
}
