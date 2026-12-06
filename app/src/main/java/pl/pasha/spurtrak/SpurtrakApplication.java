package pl.pasha.spurtrak;

import android.app.Application;

public final class SpurtrakApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        AppLock.register(this);
        BackendClient.BASE_URL=getSharedPreferences("service",MODE_PRIVATE).getString("url",BackendClient.DEFAULT_URL);
    }
}
