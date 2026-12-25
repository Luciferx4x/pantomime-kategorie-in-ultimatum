package de.zeitkreis.app;

import android.app.*;
import android.os.Bundle;

public class App extends Application implements Application.ActivityLifecycleCallbacks {
    static volatile int visible;
    @Override public void onCreate() { super.onCreate(); S.init(this); Tls.init(this); Rem.channels(this); registerActivityLifecycleCallbacks(this); }
    @Override public void onActivityStarted(Activity a) { if (visible++ == 0) { Sync.get(this).start(); Device.start(this); Net.bg.execute(() -> { Job.plan(this); Rem.run(this); Job.refresh(this, false); }); } }
    @Override public void onActivityStopped(Activity a) { if (--visible == 0) { Sync.get(this).stop(); Device.stop(this); } }
    @Override public void onActivityCreated(Activity a, Bundle b) { }
    @Override public void onActivityResumed(Activity a) { }
    @Override public void onActivityPaused(Activity a) { }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
    @Override public void onActivityDestroyed(Activity a) { }
}
