package com.sampmobile.launcher;

import android.app.Application;

import com.sampmobile.launcher.utils.Tr;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Tr.init(this);
    }
}
