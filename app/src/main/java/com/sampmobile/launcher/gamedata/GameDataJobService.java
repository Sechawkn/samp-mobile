package com.sampmobile.launcher.gamedata;

import android.annotation.TargetApi;
import android.app.NotificationManager;
import android.app.job.JobParameters;
import android.app.job.JobService;
import android.os.Build;

/** Android 14+ user-initiated data transfer job. */
@TargetApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
public final class GameDataJobService extends JobService implements GameDataController.Listener {
    private JobParameters parameters;

    @Override
    public boolean onStartJob(JobParameters params) {
        parameters = params;
        update();
        GameDataController.addListener(this);
        new Thread(() -> {
            GameDataController.execute();
            jobFinished(params, false);
        }, "GameData").start();
        return true;
    }

    private void update() {
        setNotification(parameters, GameDataController.NOTIFICATION_ID, GameDataNotification.build(this),
                JOB_END_NOTIFICATION_POLICY_REMOVE);
    }

    @Override
    public void onGameDataChanged() {
        if (GameDataController.state().running) {
            getSystemService(NotificationManager.class)
                    .notify(GameDataController.NOTIFICATION_ID, GameDataNotification.build(this));
        }
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        GameDataController.cancel();
        return false;
    }

    @Override
    public void onDestroy() {
        GameDataController.removeListener(this);
        super.onDestroy();
    }
}
