package app.bluetoothtransferunlock.core;

import androidx.annotation.NonNull;

/**
 * Names of the four feature switches. All default to OFF.
 *
 * <p>The values live in exactly one place: the libxposed RemotePreferences group
 * {@link #REMOTE_GROUP}, which the LSPosed framework stores inside its own private
 * data directory. The module app holds no local copy, so a backup restored onto
 * another device (any backup or clone tool, adb backup) carries nothing
 * over. If the framework service is not
 * bound, the UI reports the module as not activated and no switch can be flipped.</p>
 */
public final class FeaturePrefs {

    /** RemotePreferences group shared by the settings app and the hooked processes. */
    public static final String REMOTE_GROUP = "btu_settings";

    /** Feature 1: inbound OPP accepts every file type. */
    public static final String KEY_RECEIVE = "feature_receive_all_types";

    /** Feature 2: outbound OPP shares every file type. */
    public static final String KEY_SEND = "feature_send_all_types";

    /** Feature 3: always discoverable, no pairing page needed. */
    public static final String KEY_DISCOVERABLE = "feature_always_discoverable";

    /** Feature 4: Bluetooth row in every app's share sheet (system scope). */
    public static final String KEY_SHARE_SHEET = "feature_share_sheet_row";

    private FeaturePrefs() {
    }

    public static boolean defaultEnabled() {
        return false;
    }

    /** @return the scope entries a feature needs in LSPosed before it may be turned on. */
    @NonNull
    public static String[] requiredScope(@NonNull String key) {
        if (KEY_SHARE_SHEET.equals(key)) {
            // The share-sheet row is injected into system_server's intent resolution;
            // LSPosed lists the system framework as "system" or "android".
            return new String[]{"system", "android"};
        }
        // Features 1-3 all live in com.android.bluetooth.
        return new String[]{"com.android.bluetooth"};
    }
}
