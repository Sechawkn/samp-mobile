package com.sampmobile.launcher.ui.fragment;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.sampmobile.launcher.MainActivity;
import com.sampmobile.launcher.R;
import com.sampmobile.launcher.files.FileBrowser;
import com.sampmobile.launcher.ui.Segments;
import com.sampmobile.launcher.utils.LauncherThemeManager;
import com.sampmobile.launcher.utils.ModManager;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The Files page: the game folder, MonetLoader scripts and the ModLoader folder. */
public class FilesFragment extends Fragment {

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<File> entries = new ArrayList<>();
    private FileBrowser browser;
    private File dir;
    private int tab;
    private TextView[] tabs;
    private TextView subtitle;
    private TextView path;
    private TextView empty;
    private EditText search;
    private final Adapter adapter = new Adapter();

    private final ActivityResultLauncher<String[]> picker =
            registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(), this::importUris);

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_files, container, false);
        subtitle = v.findViewById(R.id.fm_subtitle);
        path = v.findViewById(R.id.fm_path);
        empty = v.findViewById(R.id.fm_empty);
        search = v.findViewById(R.id.fm_search);
        tabs = new TextView[]{v.findViewById(R.id.fm_tab_game), v.findViewById(R.id.fm_tab_monet),
                v.findViewById(R.id.fm_tab_loader)};
        tabs[1].setText("MonetLoader");
        tabs[2].setText("Loader");
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            tabs[i].setOnClickListener(x -> openTab(index));
        }
        RecyclerView list = v.findViewById(R.id.fm_list);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);

        v.findViewById(R.id.fm_refresh).setOnClickListener(x -> reload());
        v.findViewById(R.id.fm_add).setOnClickListener(x -> askName(R.string.fm_new_folder, "",
                name -> report(browser.createFolder(dir, name))));
        v.findViewById(R.id.fm_import).setOnClickListener(x -> picker.launch(new String[]{"*/*"}));
        v.findViewById(R.id.fm_mods).setOnClickListener(x -> ((MainActivity) requireActivity()).openModManager());
        v.findViewById(R.id.fm_up).setOnClickListener(x -> goUp());
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                reload();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        openTab(0);
        return v;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        io.shutdown();
    }

    /** Re-reads the folder; the page is kept alive while hidden, so this runs on every visit. */
    public void onPageShown() {
        if (getView() != null) {
            Segments.select(tab, tabs);
            reload();
        }
    }

    /** Back key and back button: one folder up; false when already at the top of the tab. */
    public boolean goUp() {
        if (browser == null || dir.equals(browser.root())) return false;
        dir = dir.getParentFile();
        search.setText("");
        reload();
        return true;
    }

    private void openTab(int index) {
        tab = index;
        Context ctx = requireContext();
        File root = index == 0 ? ModManager.getGameFilesDir(ctx)
                : index == 1 ? ModManager.getMonetDir(ctx) : ModManager.getModLoaderDir(ctx);
        if (root != null && !root.exists()) root.mkdirs();
        browser = root == null ? null : new FileBrowser(root);
        dir = root;
        Segments.select(index, tabs);
        search.setText("");
        reload();
    }

    private void reload() {
        entries.clear();
        String query = search.getText().toString();
        if (browser != null) {
            if (!dir.isDirectory()) dir = browser.root();
            entries.addAll(browser.list(dir, query));
            String relative = dir.getAbsolutePath().substring(browser.root().getAbsolutePath().length());
            path.setText(tabs[tab].getText() + relative);
        }
        subtitle.setText(getString(R.string.fm_subtitle, tabs[tab].getText(), entries.size()));
        empty.setText(query.isEmpty() ? R.string.fm_empty : R.string.fm_no_match);
        empty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    private void report(boolean ok) {
        if (!ok) Toast.makeText(requireContext(), R.string.fm_bad_name, Toast.LENGTH_LONG).show();
        reload();
    }

    private interface NameAction {
        void run(String name);
    }

    private void askName(int title, String current, NameAction action) {
        if (browser == null) return;
        EditText input = new EditText(requireContext());
        input.setSingleLine(true);
        input.setText(current);
        new AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setView(input)
                .setPositiveButton(R.string.fm_ok, (d, w) -> action.run(input.getText().toString()))
                .setNegativeButton(R.string.fm_cancel, null)
                .show();
    }

    private void showMenu(View anchor, File file) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, 1, 0, R.string.fm_rename);
        menu.getMenu().add(0, 2, 1, R.string.fm_delete);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                askName(R.string.fm_rename, file.getName(), name -> report(browser.rename(file, name)));
            } else {
                confirmDelete(file);
            }
            return true;
        });
        menu.show();
    }

    private void confirmDelete(File file) {
        new AlertDialog.Builder(requireContext())
                .setMessage(getString(R.string.fm_delete_confirm, file.getName()))
                .setPositiveButton(R.string.fm_delete, (d, w) -> {
                    FileBrowser current = browser;
                    io.execute(() -> {
                        boolean ok = current.delete(file);
                        onUi(() -> {
                            if (!ok) Toast.makeText(requireContext(), R.string.fm_failed, Toast.LENGTH_LONG).show();
                            reload();
                        });
                    });
                })
                .setNegativeButton(R.string.fm_cancel, null)
                .show();
    }

    private void importUris(List<Uri> uris) {
        if (uris == null || uris.isEmpty() || browser == null) return;
        Context app = requireContext().getApplicationContext();
        FileBrowser current = browser;
        File target = dir;
        io.execute(() -> {
            ContentResolver resolver = app.getContentResolver();
            int done = 0;
            for (Uri uri : uris) {
                try (InputStream in = resolver.openInputStream(uri)) {
                    String name = ModManager.queryDisplayName(app, uri);
                    if (in == null || name == null) continue;
                    current.importStream(target, name, in);
                    done++;
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
            int imported = done;
            onUi(() -> {
                Toast.makeText(app, app.getString(R.string.fm_imported, imported, uris.size() - imported),
                        Toast.LENGTH_LONG).show();
                reload();
            });
        });
    }

    private void onUi(Runnable action) {
        if (getActivity() == null) return;
        getActivity().runOnUiThread(() -> {
            if (isAdded() && getView() != null) action.run();
        });
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_file_entry, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            File file = entries.get(position);
            boolean folder = file.isDirectory();
            holder.icon.setImageResource(folder ? R.drawable.ic_nav_files : R.drawable.ic_file_item);
            holder.icon.setColorFilter(LauncherThemeManager.getAccentColor(holder.icon.getContext()));
            holder.name.setText(file.getName());
            holder.type.setText(folder ? R.string.fm_folder : R.string.fm_file);
            holder.size.setText(folder ? "—" : FileBrowser.formatSize(file.length()));
            holder.itemView.setOnClickListener(v -> {
                if (folder) {
                    dir = file;
                    search.setText("");
                    reload();
                } else {
                    showMenu(holder.menu, file);
                }
            });
            holder.menu.setOnClickListener(v -> showMenu(v, file));
        }

        @Override
        public int getItemCount() {
            return entries.size();
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;
        final TextView type;
        final TextView size;
        final View menu;

        Holder(View v) {
            super(v);
            icon = v.findViewById(R.id.fe_icon);
            name = v.findViewById(R.id.fe_name);
            type = v.findViewById(R.id.fe_type);
            size = v.findViewById(R.id.fe_size);
            menu = v.findViewById(R.id.fe_menu);
        }
    }
}
