package com.sampmobile.launcher.gamedata;

import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Keeps the download alive on Android 13 and older. */
public final class GameDataService extends Service implements GameDataController.Listener {
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(GameDataController.NOTIFICATION_ID, GameDataNotification.build(this));
        GameDataController.addListener(this);
        new Thread(() -> {
            GameDataController.execute();
            if (!GameDataController.state().running) stopSelf();
        }, "GameData").start();
        return START_NOT_STICKY;
    }

    @Override
    public void onGameDataChanged() {
        if (!GameDataController.state().running) {
            stopSelf();
            return;
        }
        getSystemService(NotificationManager.class)
                .notify(GameDataController.NOTIFICATION_ID, GameDataNotification.build(this));
    }

    @Override
    public void onDestroy() {
        GameDataController.removeListener(this);
        stopForeground(true);
        super.onDestroy();
    }
}
