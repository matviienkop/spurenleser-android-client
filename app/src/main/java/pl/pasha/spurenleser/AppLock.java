package pl.pasha.spurenleser;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;

final class AppLock implements Application.ActivityLifecycleCallbacks {
    private static final AppLockState STATE = new AppLockState();

    private AppLock() { }
    static void register(Application application) {
        application.registerActivityLifecycleCallbacks(new AppLock());
    }
    static boolean enabled(Context context) {
        return context.getSharedPreferences("app_security", Context.MODE_PRIVATE)
                .getBoolean("biometric_lock", false);
    }
    static boolean locked(Context context) { return enabled(context) && !STATE.isUnlocked(); }
    static void unlock() { STATE.unlock(); }
    static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("app_security", Context.MODE_PRIVATE).edit()
                .putBoolean("biometric_lock", enabled).apply();
        unlock();
    }
    @Override public void onActivityStarted(Activity activity) { STATE.started(); }
    @Override public void onActivityStopped(Activity activity) {
        STATE.stopped(activity.isChangingConfigurations());
    }
    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityResumed(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) { }
}
