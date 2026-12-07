package pl.pasha.spurenleser;

import android.app.Application;

public final class SpurenleserApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        AppLock.register(this);
        BackendClient.BASE_URL=getSharedPreferences("service",MODE_PRIVATE).getString("url",BackendClient.DEFAULT_URL);
    }
}
