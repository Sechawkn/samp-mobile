package com.sampmobile.launcher.gamedata;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.View;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.sampmobile.launcher.MainActivity;
import com.sampmobile.launcher.R;
import com.sampmobile.launcher.ui.AppLanguage;
import com.sampmobile.launcher.ui.GameDataImportDialog;
import com.sampmobile.launcher.utils.LauncherThemeManager;

import java.io.File;
import java.util.Locale;

/** Choose, download, check and repair the game data. */
public class GameDataActivity extends AppCompatActivity implements GameDataController.Listener {
    /** Set when shown at startup, so leaving continues to the launcher. */
    public static final String EXTRA_FROM_SPLASH = "from_splash";

    private boolean checking;
    private GameDataStatus lastStatus;

    private final ActivityResultLauncher<String[]> zipPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::importZip);
    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {});

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLanguage.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_game_data);

        ((EditText) findViewById(R.id.gd_source)).setText(GameDataController.sourceUrl(this));
        findViewById(R.id.gd_source_save).setOnClickListener(v -> saveSource());
        findViewById(R.id.gd_lite_download).setOnClickListener(v -> confirm(PackageType.LITE));
        findViewById(R.id.gd_full_download).setOnClickListener(v -> confirm(PackageType.FULL));
        findViewById(R.id.gd_cancel).setOnClickListener(v -> GameDataController.cancel());
        findViewById(R.id.gd_import).setOnClickListener(v ->
                zipPicker.launch(new String[]{"application/zip", "application/octet-stream", "*/*"}));
        findViewById(R.id.gd_repair).setOnClickListener(v -> check());
        findViewById(R.id.gd_leave).setOnClickListener(v -> leave());

        GameDataController.recoverIfIdle(this);
        loadSizes();
    }

    @Override
    protected void onResume() {
        super.onResume();
        GameDataController.addListener(this);
        int accent = LauncherThemeManager.getAccentColor(this);
        LauncherThemeManager.applyThemeToTree(findViewById(R.id.gd_root), accent);
        ((ProgressBar) findViewById(R.id.gd_bar)).setProgressTintList(ColorStateList.valueOf(accent));
        render();
    }

    @Override
    protected void onPause() {
        GameDataController.removeListener(this);
        super.onPause();
    }

    @Override
    public void onGameDataChanged() {
        render();
    }

    private void importZip(Uri uri) {
        if (uri != null) GameDataImportDialog.startImport(this, uri, this::render);
    }

    private void saveSource() {
        String url = ((EditText) findViewById(R.id.gd_source)).getText().toString().trim();
        if (!url.isEmpty() && !url.startsWith("https://")) {
            Toast.makeText(this, R.string.gd_source_https, Toast.LENGTH_LONG).show();
            return;
        }
        GameDataController.setSourceUrl(this, url);
        loadSizes();
        render();
    }

    private void loadSizes() {
        String url = GameDataController.sourceUrl(this);
        for (PackageType type : PackageType.values()) {
            TextView view = findViewById(type == PackageType.LITE ? R.id.gd_lite_size : R.id.gd_full_size);
            if (url.isEmpty()) {
                view.setText(R.string.gd_size_unknown);
                continue;
            }
            view.setText(R.string.gd_size_loading);
            File files = getExternalFilesDir(null);
            new Thread(() -> {
                PackManifest manifest = null;
                try {
                    manifest = new GameDataSession(files, url, new OkHttpTransport(), File::getUsableSpace)
                            .fetchManifest(type);
                } catch (GameDataException e) {
                    e.printStackTrace();
                }
                PackManifest result = manifest;
                runOnUiThread(() -> {
                    if (isDestroyed() || !url.equals(GameDataController.sourceUrl(this))) return;
                    view.setText(result == null ? getString(R.string.gd_size_unknown)
                            : getString(R.string.gd_size, size(result.downloadSize), size(result.installedSize)));
                });
            }, "GameDataSize").start();
        }
    }

    private String size(long bytes) {
        return Formatter.formatShortFileSize(this, bytes);
    }

    private GameDataStatus status() {
        return GameDataStatus.inspect(getExternalFilesDir(null), false);
    }

    private void confirm(PackageType type) {
        if (status().kind == GameDataStatus.Kind.MISSING) {
            start(type);
            return;
        }
        String name = type == PackageType.LITE ? "Lite" : "Full";
        new AlertDialog.Builder(this)
                .setTitle(R.string.gd_confirm_title)
                .setMessage(getString(R.string.gd_confirm_message, name))
                .setPositiveButton(R.string.gd_download, (d, w) -> start(type))
                .setNegativeButton(R.string.gd_cancel, null)
                .show();
    }

    private void start(PackageType type) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
        GameDataController.start(this, type);
    }

    /** Full check: reads and hashes every installed file. */
    private void check() {
        checking = true;
        render();
        File files = getExternalFilesDir(null);
        new Thread(() -> {
            GameDataStatus result = GameDataStatus.inspect(files, true);
            runOnUiThread(() -> {
                checking = false;
                if (isDestroyed()) return;
                render();
                if (result.problems.isEmpty()) {
                    Toast.makeText(this, R.string.gd_check_ok, Toast.LENGTH_LONG).show();
                    return;
                }
                StringBuilder list = new StringBuilder(
                        getString(R.string.gd_status_damaged, result.problems.size()));
                for (int i = 0; i < Math.min(10, result.problems.size()); i++) {
                    list.append("\n• ").append(result.problems.get(i));
                }
                AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                        .setMessage(list.toString())
                        .setNegativeButton(R.string.gd_cancel, null);
                if (result.recorded != null) {
                    dialog.setPositiveButton(R.string.gd_reinstall, (d, w) -> start(result.recorded));
                }
                dialog.show();
            });
        }, "GameDataCheck").start();
    }

    private void render() {
        GameDataController.State state = GameDataController.state();
        // scanning every installed file is too slow to repeat on each progress update
        if (lastStatus == null || !state.running) lastStatus = status();
        GameDataStatus data = lastStatus;
        boolean busy = state.running || checking;
        boolean hasSource = !GameDataController.sourceUrl(this).isEmpty();

        TextView statusView = findViewById(R.id.gd_status);
        if (checking) {
            statusView.setText(R.string.gd_checking);
        } else if (data.kind == GameDataStatus.Kind.DAMAGED) {
            statusView.setText(getString(R.string.gd_status_damaged, data.problems.size()));
        } else {
            statusView.setText(data.kind == GameDataStatus.Kind.LITE ? R.string.gd_status_lite
                    : data.kind == GameDataStatus.Kind.FULL ? R.string.gd_status_full
                    : data.kind == GameDataStatus.Kind.MANUAL ? R.string.gd_status_manual
                    : R.string.gd_status_missing);
        }

        findViewById(R.id.gd_no_source).setVisibility(hasSource ? View.GONE : View.VISIBLE);
        for (int id : new int[]{R.id.gd_lite_download, R.id.gd_full_download}) {
            enable(id, hasSource && !busy);
        }
        for (int id : new int[]{R.id.gd_import, R.id.gd_source_save, R.id.gd_source}) {
            enable(id, !busy);
        }
        enable(R.id.gd_repair, !busy && data.kind != GameDataStatus.Kind.MISSING);
        ((TextView) findViewById(R.id.gd_leave)).setText(data.playable() ? R.string.gd_continue : R.string.gd_later);

        boolean done = !state.running && state.error == null && state.stage == GameDataSession.Stage.DONE;
        boolean show = state.running || state.error != null || done;
        findViewById(R.id.gd_progress_panel).setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;

        TextView stage = findViewById(R.id.gd_stage);
        if (state.error != null) {
            stage.setText(message(state.error));
        } else if (state.cancelling) {
            stage.setText(R.string.gd_stage_cancelling);
        } else {
            stage.setText(state.stage == GameDataSession.Stage.DOWNLOAD ? R.string.gd_stage_download
                    : state.stage == GameDataSession.Stage.EXTRACT ? R.string.gd_stage_extract
                    : state.stage == GameDataSession.Stage.DONE ? R.string.gd_stage_done
                    : R.string.gd_stage_manifest);
        }
        int percent = state.total > 0 ? (int) (state.done * 100 / state.total) : 0;
        ProgressBar bar = findViewById(R.id.gd_bar);
        bar.setIndeterminate(state.running && state.total <= 0);
        bar.setProgress(percent);
        ((TextView) findViewById(R.id.gd_file)).setText(state.running ? state.file : "");
        ((TextView) findViewById(R.id.gd_percent)).setText(state.total > 0
                ? String.format(Locale.US, "%d%%  •  %s / %s", percent, size(state.done), size(state.total)) : "");
        findViewById(R.id.gd_cancel).setVisibility(state.running ? View.VISIBLE : View.GONE);
        enable(R.id.gd_cancel, !state.cancelling);
    }

    private void enable(int id, boolean enabled) {
        View view = findViewById(id);
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.4f);
    }

    private String message(GameDataException error) {
        switch (error.code) {
            case NO_SOURCE: return getString(R.string.gd_err_no_source);
            case BAD_MANIFEST: return getString(R.string.gd_err_manifest);
            case NETWORK: return getString(R.string.gd_err_network);
            case HTTP: return getString(R.string.gd_err_http);
            case INSUFFICIENT_STORAGE:
                String detail = String.valueOf(error.getMessage());
                String bytes = detail.substring(detail.lastIndexOf(' ') + 1);
                return bytes.matches("\\d+")
                        ? getString(R.string.gd_err_storage_needed, size(Long.parseLong(bytes)))
                        : getString(R.string.gd_err_storage);
            case SIZE_MISMATCH:
            case CHECKSUM_MISMATCH: return getString(R.string.gd_err_verify);
            case CORRUPT_ARCHIVE:
            case UNSAFE_PATH: return getString(R.string.gd_err_archive);
            case CANCELLED: return getString(R.string.gd_err_cancelled);
            default: return getString(R.string.gd_err_extraction);
        }
    }

    private void leave() {
        if (getIntent().getBooleanExtra(EXTRA_FROM_SPLASH, false)) {
            Intent intent = new Intent(this, MainActivity.class);
            intent.putExtra("extra_check", "sampmobile1337");
            startActivity(intent);
        }
        finish();
    }
}
