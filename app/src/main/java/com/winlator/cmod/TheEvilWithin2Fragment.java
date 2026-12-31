package com.winlator.cmod;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contentdialog.GraphicsDriverConfigDialog;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.contents.ContentsManager;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/** Minimal single-game front end. Runtime and graphics configuration remain Winlator-native. */
public final class TheEvilWithin2Fragment extends Fragment {
    private static final String PREFS = "tew2_launcher";
    private static final String KEY_GAME_DIR = "game_directory";
    private static final String EXE_NAME = "EvilWithin2.exe";
    private ActivityResultLauncher<Uri> folderPicker;
    private TextView status;
    private Button play;
    private File gameExe;

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        folderPicker = registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
            if (uri == null) return;
            requireContext().getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            File folder = resolvePrimaryStorageFolder(uri);
            if (folder == null) {
                showStatus("No se pudo resolver la carpeta. Selecciona una carpeta del almacenamiento interno.");
                return;
            }
            File exe = findGameExe(folder);
            if (exe == null) {
                gameExe = null;
                play.setEnabled(false);
                showStatus("No se encontró " + EXE_NAME + ". Selecciona la carpeta correcta de The Evil Within 2.");
                return;
            }
            gameExe = exe;
            requireContext().getSharedPreferences(PREFS, 0).edit()
                    .putString(KEY_GAME_DIR, folder.getAbsolutePath()).apply();
            showStatus("Juego detectado\n" + exe.getAbsolutePath());
            play.setEnabled(true);
        });
    }

    @Nullable private File resolvePrimaryStorageFolder(Uri treeUri) {
        try {
            String id = DocumentsContract.getTreeDocumentId(treeUri);
            if (id.startsWith("primary:")) {
                String relative = id.substring("primary:".length());
                return new File(Environment.getExternalStorageDirectory(), relative);
            }
        } catch (Exception ignored) {}
        return null;
    }

    @Nullable private File findGameExe(File folder) {
        File direct = new File(folder, EXE_NAME);
        if (direct.isFile()) return direct;
        File[] children = folder.listFiles();
        if (children == null) return null;
        for (File child : children) {
            if (child.isDirectory() && !child.getName().startsWith(".")) {
                File nested = new File(child, EXE_NAME);
                if (nested.isFile()) return nested;
            }
        }
        return null;
    }

    @NonNull @Override public View onCreateView(@NonNull android.view.LayoutInflater inflater,
            @Nullable ViewGroup parent, @Nullable Bundle state) {
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(30), dp(24), dp(24));
        root.setBackgroundColor(0xFF08090D);

        TextView title = new TextView(requireContext());
        title.setText("THE EVIL WITHIN 2");
        title.setTextColor(0xFFE53935);
        title.setTextSize(25);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = new TextView(requireContext());
        subtitle.setText("ANDROID • WINLATOR LUDASHI");
        subtitle.setTextColor(0xFFB8BBC4);
        subtitle.setTextSize(11);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2);
        subParams.topMargin = dp(8);
        root.addView(subtitle, subParams);

        status = new TextView(requireContext());
        status.setText("Selecciona la carpeta donde está instalado The Evil Within 2.");
        status.setTextColor(0xFFE0E0E0);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(16), dp(24), dp(16), dp(24));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, 0, 1);
        root.addView(status, statusParams);

        Button select = makeButton("SELECCIONAR CARPETA");
        select.setOnClickListener(v -> folderPicker.launch(null));
        root.addView(select, buttonParams());

        play = makeButton("JUGAR");
        play.setEnabled(false);
        play.setOnClickListener(v -> launchGame());
        LinearLayout.LayoutParams playParams = buttonParams();
        playParams.topMargin = dp(12);
        root.addView(play, playParams);

        Button settings = makeButton("CONFIGURACIÓN • DRIVER");
        settings.setOnClickListener(v -> openDriverSettings(v));
        LinearLayout.LayoutParams settingsParams = buttonParams();
        settingsParams.topMargin = dp(12);
        root.addView(settings, settingsParams);

        restoreGameSelection();
        return root;
    }

    private void restoreGameSelection() {
        String path = requireContext().getSharedPreferences(PREFS, 0).getString(KEY_GAME_DIR, "");
        if (path.isEmpty()) return;
        File folder = new File(path);
        gameExe = findGameExe(folder);
        if (gameExe != null) {
            showStatus("Juego detectado\n" + gameExe.getAbsolutePath());
            play.setEnabled(true);
        }
    }

    private void launchGame() {
        if (gameExe == null || !gameExe.isFile()) {
            play.setEnabled(false);
            showStatus("Selecciona de nuevo la carpeta del juego.");
            return;
        }
        ArrayList<Container> containers = new ContainerManager(requireContext()).getContainers();
        if (containers.isEmpty()) {
            Toast.makeText(requireContext(), "Primero falta crear el contenedor de Winlator.", Toast.LENGTH_LONG).show();
            return;
        }
        Container container = containers.get(0);
        File storage = Environment.getExternalStorageDirectory();
        String absolute = gameExe.getAbsolutePath();
        if (!absolute.startsWith(storage.getAbsolutePath() + File.separator)) {
            Toast.makeText(requireContext(), "El juego debe estar en el almacenamiento interno compartido.", Toast.LENGTH_LONG).show();
            return;
        }
        String windowsPath = "F:\\" + absolute.substring(storage.getAbsolutePath().length() + 1).replace('/', '\\');
        File desktop = container.getDesktopDir();
        if (!desktop.exists()) desktop.mkdirs();
        File shortcutFile = new File(desktop, "The Evil Within 2.desktop");
        String content = "[Desktop Entry]\nName=The Evil Within 2\nExec=wine \"" + windowsPath + "\"\nType=Application\nStartupWMClass=EvilWithin2\n";
        try (FileOutputStream output = new FileOutputStream(shortcutFile)) {
            output.write(content.getBytes(StandardCharsets.UTF_8));
            FileUtils.chmod(shortcutFile, 0755);
            Shortcut shortcut = new Shortcut(container, shortcutFile);
            Intent intent = new Intent(requireContext(), XServerDisplayActivity.class);
            intent.putExtra("container_id", container.id);
            intent.putExtra("shortcut_path", shortcutFile.getAbsolutePath());
            intent.putExtra("shortcut_name", shortcut.name);
            startActivity(intent);
        } catch (Exception error) {
            Toast.makeText(requireContext(), "No se pudo preparar el acceso al juego: " + error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void openDriverSettings(View anchor) {
        ArrayList<Container> containers = new ContainerManager(requireContext()).getContainers();
        if (containers.isEmpty()) {
            Toast.makeText(requireContext(), "Crea primero el contenedor Winlator para configurar su driver.", Toast.LENGTH_LONG).show();
            return;
        }
        Container container = containers.get(0);
        TextView value = new TextView(requireContext());
        value.setTag(container.getGraphicsDriverConfig());
        GraphicsDriverConfigDialog dialog = new GraphicsDriverConfigDialog(value, container.getGraphicsDriver(), value);
        dialog.show();
        dialog.setOnDismissListener(d -> {
            Object updated = value.getTag();
            if (updated instanceof String) {
                container.setGraphicsDriverConfig((String) updated);
                container.saveData();
            }
        });
    }

    private Button makeButton(String text) {
        Button button = new Button(requireContext());
        button.setText(text);
        button.setTextColor(0xFFFFFFFF);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF8E171B));
        return button;
    }

    private LinearLayout.LayoutParams buttonParams() {
        return new LinearLayout.LayoutParams(-1, dp(54));
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void showStatus(String value) { if (status != null) status.setText(value); }
}
