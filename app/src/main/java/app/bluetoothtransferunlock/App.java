package app.bluetoothtransferunlock;

import android.app.Application;

import app.bluetoothtransferunlock.core.RemoteSettings;

/**
 * Binds the LSPosed service as early as possible so the settings activity
 * already has remote preferences and the scope list when it opens. The service
 * binder is delivered through the {@code XposedProvider} the libxposed service
 * library merges into the manifest.
 */
public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        RemoteSettings.get().bind();
    }
}
