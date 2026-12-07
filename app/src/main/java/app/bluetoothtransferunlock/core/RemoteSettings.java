package app.bluetoothtransferunlock.core;

import android.content.SharedPreferences;

import androidx.annotation.AnyThread;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/**
 * App-process handle for the module's settings.
 *
 * <p>All state lives in the LSPosed-managed remote preferences group; nothing is
 * ever written to this app's own data directory, which is what makes backup/restore
 * to another device carry no settings at all. The service binder arrives through the
 * {@code XposedProvider} the service library declares in the merged manifest, so
 * binding works even before the user unlocks the device.</p>
 */
public final class RemoteSettings implements XposedServiceHelper.OnServiceListener {

    public interface Listener {
        /** Called on the main thread whenever the bound state or the scope may have changed. */
        void onStateChanged();
    }

    @Nullable
    private static volatile RemoteSettings instance;

    @Nullable
    private volatile XposedService service;

    @Nullable
    private volatile SharedPreferences prefs;

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private RemoteSettings() {
    }

    @MainThread
    @NonNull
    public static RemoteSettings get() {
        RemoteSettings local = instance;
        if (local == null) {
            synchronized (RemoteSettings.class) {
                local = instance;
                if (local == null) {
                    local = new RemoteSettings();
                    instance = local;
                }
            }
        }
        return local;
    }

    /** Idempotent; call from the activity (or Application) once per process. */
    @MainThread
    public void bind() {
        try {
            XposedServiceHelper.registerListener(this);
        } catch (Throwable t) {
            // LSPosed absent: callbacks simply never fire, stays "not activated".
        }
    }

    public void addListener(@NonNull Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    private void notifyChanged() {
        for (Listener listener : listeners) {
            listener.onStateChanged();
        }
    }

    /** @return true when the framework service is bound (module activated somewhere). */
    public boolean isActivated() {
        return service != null;
    }

    /** @return the LSPosed scope list, or null when not bound / query failed. */
    @AnyThread
    @Nullable
    public List<String> getScope() {
        XposedService current = service;
        if (current == null) {
            return null;
        }
        try {
            return current.getScope();
        } catch (Throwable t) {
            return null;
        }
    }

    /** @return true when the feature's scope requirement is ticked in LSPosed. */
    public boolean isScopeSatisfied(@NonNull String featureKey) {
        List<String> scope = getScope();
        if (scope == null) {
            return false;
        }
        for (String required : FeaturePrefs.requiredScope(featureKey)) {
            if (scope.contains(required)) {
                return true;
            }
        }
        return false;
    }

    /** Reads a switch; OFF whenever the service is not bound (read-only null-safe). */
    public boolean isEnabled(@NonNull String key) {
        SharedPreferences current = prefs;
        if (current == null) {
            return FeaturePrefs.defaultEnabled();
        }
        try {
            return current.getBoolean(key, FeaturePrefs.defaultEnabled());
        } catch (Throwable t) {
            return FeaturePrefs.defaultEnabled();
        }
    }

    /**
     * Writes a switch. Returns false (and writes nothing) when the service is not
     * bound or the write failed - the caller then shows the "not activated" state.
     */
    public boolean setEnabled(@NonNull String key, boolean enabled) {
        SharedPreferences current = prefs;
        if (current == null) {
            return false;
        }
        try {
            return current.edit().putBoolean(key, enabled).commit();
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void onServiceBind(@NonNull XposedService bound) {
        service = bound;
        try {
            prefs = bound.getRemotePreferences(FeaturePrefs.REMOTE_GROUP);
        } catch (Throwable t) {
            prefs = null;
        }
        notifyChanged();
    }

    @Override
    public void onServiceDied(@NonNull XposedService dead) {
        service = null;
        prefs = null;
        notifyChanged();
    }
}
