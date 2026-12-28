package com.sampmobile.launcher.gamedata;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.sampmobile.launcher.R;
import com.sampmobile.launcher.ui.AppLanguage;

final class GameDataNotification {
    private static final String CHANNEL = "gamedata";

    private GameDataNotification() {}

    static Notification build(Context context) {
        Context localized = AppLanguage.wrap(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    localized.getString(R.string.gd_notification_channel), NotificationManager.IMPORTANCE_LOW));
        }
        GameDataController.State state = GameDataController.state();
        int percent = state.total > 0 ? (int) (state.done * 100 / state.total) : 0;
        PendingIntent open = PendingIntent.getActivity(context, 0,
                new Intent(context, GameDataActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE);
        int title = state.stage == GameDataSession.Stage.EXTRACT
                ? R.string.gd_stage_extract : R.string.gd_stage_download;
        return new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(localized.getString(title))
                .setContentText(state.file)
                .setContentIntent(open)
                .setProgress(100, percent, state.total <= 0)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build();
    }
}
