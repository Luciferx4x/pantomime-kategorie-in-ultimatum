package de.zeitkreis.app;

import android.app.*;
import android.os.Bundle;

public class App extends Application implements Application.ActivityLifecycleCallbacks {
    static volatile int visible;
    @Override public void onCreate() { super.onCreate(); S.init(this); Tls.init(this); Rem.channels(this); registerActivityLifecycleCallbacks(this); }
    @Override public void onActivityStarted(Activity a) { if (visible++ == 0) { Sync.get(this).start(); Device.start(this); Net.bg.execute(() -> { Job.plan(this); Rem.run(this); Job.refresh(this, false); }); } }
    @Override public void onActivityStopped(Activity a) { if (--visible == 0) { Sync.get(this).stop(); Device.stop(this); Updater.left(this); } }
    @Override public void onActivityCreated(Activity a, Bundle b) { }
    @Override public void onActivityResumed(Activity a) { Updater.resumed(a); if (a instanceof MainActivity) a.getWindow().getDecorView().postDelayed(() -> Updater.opened((MainActivity) a), 1500); }
    @Override public void onActivityPaused(Activity a) { }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
    @Override public void onActivityDestroyed(Activity a) { }
}
