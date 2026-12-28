package com.sampmobile.launcher.gamedata;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Process-wide state of the one download that may run; screens observe it. */
public final class GameDataController {
    private static final String PREFS = "samp_settings";
    private static final String PREF_SOURCE = "gamedata_source_url";
    static final int JOB_ID = 0x6D47;
    static final int NOTIFICATION_ID = 0x6D48;

    public interface Listener {
        void onGameDataChanged();
    }

    public static final class State {
        public final boolean running;
        public final boolean cancelling;
        public final PackageType type;
        public final GameDataSession.Stage stage;
        public final String file;
        public final long done;
        public final long total;
        /** Set after a failed or cancelled run. */
        public final GameDataException error;

        State(boolean running, boolean cancelling, PackageType type, GameDataSession.Stage stage,
              String file, long done, long total, GameDataException error) {
            this.running = running;
            this.cancelling = cancelling;
            this.type = type;
            this.stage = stage;
            this.file = file;
            this.done = done;
            this.total = total;
            this.error = error;
        }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile State state = new State(false, false, null, null, "", 0, 0, null);
    private static GameDataSession session;
    private static boolean executing;
    private static long lastNotify;

    private GameDataController() {}

    public static State state() {
        return state;
    }

    public static void addListener(Listener listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(Listener listener) {
        LISTENERS.remove(listener);
    }

    public static String sourceUrl(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_SOURCE, "").trim();
    }

    public static void setSourceUrl(Context context, String url) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PREF_SOURCE, url.trim()).apply();
    }

    /** Repairs an interrupted install; does nothing while one is running. */
    public static synchronized void recoverIfIdle(Context context) {
        File files = context.getExternalFilesDir(null);
        if (state.running || files == null) return;
        try {
            new Installer(files).recover();
        } catch (GameDataException e) {
            e.printStackTrace();
        }
    }

    public static synchronized void start(Context context, PackageType type) {
        if (state.running) return;
        Context app = context.getApplicationContext();
        File files = app.getExternalFilesDir(null);
        if (files == null) {
            publish(new State(false, false, type, null, "", 0, 0,
                    new GameDataException(GameDataException.Code.EXTRACTION, "storage unavailable")), true);
            return;
        }
        session = new GameDataSession(files, sourceUrl(app), new OkHttpTransport(), File::getUsableSpace);
        publish(new State(true, false, type, GameDataSession.Stage.MANIFEST, "", 0, 0, null), true);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                schedule(app);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(new Intent(app, GameDataService.class));
            } else {
                app.startService(new Intent(app, GameDataService.class));
            }
        } catch (RuntimeException e) {
            // the system refused background work; download while the app stays open
            e.printStackTrace();
            new Thread(GameDataController::execute, "GameData").start();
        }
    }

    /** Android 14+: a user-initiated data transfer job may run for a long download. */
    @android.annotation.TargetApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private static void schedule(Context app) {
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(app, GameDataJobService.class))
                .setUserInitiated(true)
                .setRequiredNetwork(new NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build())
                .setEstimatedNetworkBytes(1024L * 1024 * 1024, 0)
                .build();
        JobScheduler scheduler = app.getSystemService(JobScheduler.class);
        if (scheduler.schedule(job) != JobScheduler.RESULT_SUCCESS) {
            throw new IllegalStateException("job refused");
        }
    }

    /** Runs the pending download on the calling thread. Called by the service or job. */
    static void execute() {
        GameDataSession current;
        PackageType type;
        synchronized (GameDataController.class) {
            if (executing || !state.running) return;
            executing = true;
            current = session;
            type = state.type;
        }
        GameDataException error = null;
        try {
            current.run(type, (stage, file, done, total) -> {
                State old = state;
                publish(new State(true, old.cancelling, type, stage, file, done, total, null),
                        stage != old.stage);
            });
        } catch (GameDataException e) {
            error = e;
        } catch (RuntimeException e) {
            error = new GameDataException(GameDataException.Code.EXTRACTION, e.getMessage());
        }
        synchronized (GameDataController.class) {
            executing = false;
            session = null;
            State old = state;
            publish(new State(false, false, type, old.stage, "", old.done, old.total, error), true);
        }
    }

    public static synchronized void cancel() {
        if (!state.running) return;
        State old = state;
        publish(new State(true, true, old.type, old.stage, old.file, old.done, old.total, null), true);
        if (session != null) session.cancel();
        // a job that has not started yet still needs to report the cancel
        if (!executing) new Thread(GameDataController::execute, "GameData").start();
    }

    private static void publish(State next, boolean always) {
        state = next;
        long now = SystemClock.elapsedRealtime();
        if (!always && now - lastNotify < 250) return;
        lastNotify = now;
        MAIN.post(() -> {
            for (Listener listener : LISTENERS) listener.onGameDataChanged();
        });
    }
}
