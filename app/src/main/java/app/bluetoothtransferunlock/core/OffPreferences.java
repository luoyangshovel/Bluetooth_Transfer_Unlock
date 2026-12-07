package app.bluetoothtransferunlock.core;

import android.content.SharedPreferences;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/**
 * A preferences view that answers every read with the {@link FeaturePrefs} default
 * (all features OFF) and refuses writes. Used as the hook-side fallback whenever
 * the framework's remote preferences are unreachable, so a broken settings channel
 * degrades to "module does nothing" instead of crashing the target process.
 */
public final class OffPreferences implements SharedPreferences {

    @Override
    public boolean getBoolean(String key, boolean defValue) {
        return defValue;
    }

    @Override
    public String getString(String key, String defValue) {
        return defValue;
    }

    @Override
    public int getInt(String key, int defValue) {
        return defValue;
    }

    @Override
    public long getLong(String key, long defValue) {
        return defValue;
    }

    @Override
    public float getFloat(String key, float defValue) {
        return defValue;
    }

    @Override
    public Set<String> getStringSet(String key, Set<String> defValues) {
        return defValues;
    }

    @Override
    public Map<String, ?> getAll() {
        return Collections.emptyMap();
    }

    @Override
    public boolean contains(String key) {
        return false;
    }

    @Override
    public Editor edit() {
        throw new UnsupportedOperationException("hook-side preferences are read-only");
    }

    @Override
    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
    }

    @Override
    public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
    }
}
