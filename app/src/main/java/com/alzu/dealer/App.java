package com.alzu.dealer;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/** Starts the sharing with the website and tells it when the app is on screen. */
public class App extends Application {
    private int shown;

    @Override
    public void onCreate() {
        super.onCreate();
        OfficialForms.app = this;
        Prefs.start(this);
        Sync.start(this);
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityStarted(Activity a) {
                if (shown++ == 0) Sync.visible(true);
            }

            @Override
            public void onActivityStopped(Activity a) {
                if (--shown == 0) Sync.visible(false);
            }

            @Override
            public void onActivityCreated(Activity a, Bundle b) {}

            @Override
            public void onActivityResumed(Activity a) {}

            @Override
            public void onActivityPaused(Activity a) {}

            @Override
            public void onActivitySaveInstanceState(Activity a, Bundle b) {}

            @Override
            public void onActivityDestroyed(Activity a) {}
        });
    }
}
