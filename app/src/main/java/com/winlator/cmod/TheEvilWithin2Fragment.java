package com.winlator.cmod;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.graphics.Outline;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;

import java.io.InputStream;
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
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.core.ProtonPackageManager;
import com.winlator.cmod.core.DefaultComponentsInstaller;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/** Minimal single-game front end. Runtime and graphics configuration remain Winlator-native. */
public final class TheEvilWithin2Fragment extends Fragment {
    private static final String PREFS = "tew2_launcher";
    private static final String KEY_GAME_DIR = "game_directory";
    private static final String[] EXE_NAMES = {"TEW2.exe", "EvilWithin2.exe"};
    private ActivityResultLauncher<Uri> folderPicker;
    private TextView status;
    private ImageView gameArtwork;
    private Button play;
    private File gameExe;
    private ActivityResultLauncher<String> saveExportPicker;
    private ActivityResultLauncher<String[]> saveImportPicker;
    private com.winlator.cmod.container.Shortcut activeSaveShortcut;

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        saveExportPicker = registerForActivityResult(new ActivityResultContracts.CreateDocument("application/zip"), uri -> {
            if (uri != null) exportGameSave(uri);
        });
        saveImportPicker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri != null) importGameSave(uri);
        });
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
                if (gameArtwork != null) gameArtwork.setVisibility(View.GONE);
                play.setEnabled(false);
                showStatus("No se encontró TEW2.exe. Selecciona la carpeta correcta de The Evil Within 2.");
                return;
            }
            gameExe = exe;
            requireContext().getSharedPreferences(PREFS, 0).edit()
                    .putString(KEY_GAME_DIR, folder.getAbsolutePath()).apply();
            showStatus("Juego detectado\n" + exe.getAbsolutePath());
            if (gameArtwork != null) gameArtwork.setVisibility(View.VISIBLE);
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
        if (folder == null || !folder.isDirectory()) return null;
        for (String exeName : EXE_NAMES) {
            File direct = new File(folder, exeName);
            if (direct.isFile()) return direct;
        }
        File[] children = folder.listFiles();
        if (children == null) return null;
        for (File child : children) {
            if (child.isDirectory() && !child.getName().startsWith(".")) {
                for (String exeName : EXE_NAMES) {
                    File nested = new File(child, exeName);
                    if (nested.isFile()) return nested;
                }
            }
        }
        return null;
    }

    @NonNull @Override public View onCreateView(@NonNull android.view.LayoutInflater inflater,
            @Nullable ViewGroup parent, @Nullable Bundle state) {
        FrameLayout root = new FrameLayout(requireContext());
        root.setBackgroundColor(0xFF000000);

        ImageView background = new ImageView(requireContext());
        background.setImageDrawable(loadArtwork("ft_fondo.jpg"));
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(background, new FrameLayout.LayoutParams(-1, -1));

        View shade = new View(requireContext());
        shade.setBackgroundColor(0x33000000);
        root.addView(shade, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setPadding(dp(28), dp(22), dp(28), dp(22));
        FrameLayout.LayoutParams contentLp = new FrameLayout.LayoutParams(-1, -1);
        root.addView(content, contentLp);

        LinearLayout left = new LinearLayout(requireContext());
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, -1, 0.47f);
        leftLp.rightMargin = dp(20);
        content.addView(left, leftLp);

        ImageView title = new ImageView(requireContext());
        title.setImageDrawable(loadArtwork("tew2_title.png"));
        title.setScaleType(ImageView.ScaleType.FIT_CENTER);
        title.setContentDescription("THE EVIL WITHIN 2");
        left.addView(title, new LinearLayout.LayoutParams(-1, 0, 0.68f));

        LinearLayout detected = new LinearLayout(requireContext());
        detected.setOrientation(LinearLayout.VERTICAL);
        detected.setGravity(Gravity.CENTER);
        detected.setPadding(dp(10), dp(8), dp(10), dp(4));
        left.addView(detected, new LinearLayout.LayoutParams(-1, 0, 0.32f));

        status = new TextView(requireContext());
        status.setText("Selecciona la carpeta donde está instalado The Evil Within 2.");
        status.setTextColor(0xFFF0F0F0);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        detected.addView(status, new LinearLayout.LayoutParams(-1, -2));

        gameArtwork = new ImageView(requireContext());
        gameArtwork.setImageDrawable(loadArtwork("the_evil_within_2.png"));
        gameArtwork.setScaleType(ImageView.ScaleType.FIT_CENTER);
        gameArtwork.setVisibility(View.GONE);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(58), dp(58));
        iconLp.topMargin = dp(8);
        detected.addView(gameArtwork, iconLp);

        LinearLayout right = new LinearLayout(requireContext());
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER);
        content.addView(right, new LinearLayout.LayoutParams(0, -1, 0.53f));

        View topSpace = new View(requireContext());
        right.addView(topSpace, new LinearLayout.LayoutParams(-1, 0, 0.12f));

        Button select = makeArtworkButton("SELECCIONAR CARPETA", "btn_seleccionar.png");
        select.setOnClickListener(v -> folderPicker.launch(null));
        LinearLayout.LayoutParams selectLp = new LinearLayout.LayoutParams(-1, 0, 0.28f);
        selectLp.bottomMargin = dp(12);
        right.addView(select, selectLp);

        play = makeArtworkButton("JUGAR", "btn_jugar.png");
        play.setEnabled(false);
        play.setOnClickListener(v -> launchGame());
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(-1, 0, 0.28f);
        playLp.bottomMargin = dp(12);
        right.addView(play, playLp);

        android.widget.ImageButton gear = new android.widget.ImageButton(requireContext());
        gear.setImageResource(android.R.drawable.ic_menu_manage);
        gear.setColorFilter(0xFFE8E8E8);
        gear.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        gear.setContentDescription("Configuración");
        FrameLayout.LayoutParams gearLp = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.RIGHT);
        gearLp.topMargin = dp(6);
        gearLp.rightMargin = dp(8);
        root.addView(gear, gearLp);
        gear.setOnClickListener(v -> openDriverSettings(v));

        restoreGameSelection();
        root.post(() -> ensureContainer(container -> {
            if (container != null) applyFixedComponents(container);
        }));
        return root;
    }

    private void restoreGameSelection() {
        String path = requireContext().getSharedPreferences(PREFS, 0).getString(KEY_GAME_DIR, "");
        if (path.isEmpty()) return;
        File folder = new File(path);
        gameExe = findGameExe(folder);
        if (gameExe != null) {
            showStatus("Juego detectado\n" + gameExe.getAbsolutePath());
            if (gameArtwork != null) gameArtwork.setVisibility(View.VISIBLE);
            play.setEnabled(true);
        }
    }

    private void launchGame() {
        if (gameExe == null || !gameExe.isFile()) {
            play.setEnabled(false);
            showStatus("Selecciona de nuevo la carpeta del juego.");
            return;
        }
        ensureContainer(container -> launchWithContainer(container));
    }

    private void launchWithContainer(Container container) {
        if (container == null) {
            Toast.makeText(requireContext(), "No se pudo preparar el entorno Winlator.", Toast.LENGTH_LONG).show();
            return;
        }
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
        String content = "[Desktop Entry]\nName=The Evil Within 2\nExec=wine \"" + windowsPath + "\"\nType=Application\nStartupWMClass=EvilWithin2\n\n[Extra Data]\nhideCursor=1\ndisableMouse=1\nsimTouchScreen=1\n";
        try (FileOutputStream output = new FileOutputStream(shortcutFile)) {
            output.write(content.getBytes(StandardCharsets.UTF_8));
            FileUtils.chmod(shortcutFile, 0755);
            Shortcut shortcut = new Shortcut(container, shortcutFile);
            // Always activate the dedicated TEW2 touch profile before opening the game.
            // Profiles are alphabetically sorted, so resolve the index by ID instead of
            // assuming that profile 3 is always at a fixed position.
            com.winlator.cmod.inputcontrols.InputControlsManager controlsManager =
                    new com.winlator.cmod.inputcontrols.InputControlsManager(requireContext());
            ArrayList<com.winlator.cmod.inputcontrols.ControlsProfile> profiles =
                    controlsManager.getProfiles();
            int tew2ProfileIndex = -1;
            for (int i = 0; i < profiles.size(); i++) {
                if (profiles.get(i).id == 3 ||
                        "control_the_evil2".equalsIgnoreCase(profiles.get(i).getName())) {
                    profiles.get(i).setName("control_the_evil2");
                    profiles.get(i).save();
                    tew2ProfileIndex = i;
                    break;
                }
            }
            if (tew2ProfileIndex >= 0) {
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext())
                        .edit()
                        .putInt("selected_profile_index", tew2ProfileIndex)
                        .putBoolean("show_touchscreen_controls_enabled", true)
                        .apply();
            }

            Intent intent = new Intent(requireContext(), XServerDisplayActivity.class);
            intent.putExtra("container_id", container.id);
            intent.putExtra("shortcut_path", shortcutFile.getAbsolutePath());
            intent.putExtra("shortcut_name", shortcut.name);
            intent.putExtra("tew2_full_black_start", true);
            startActivity(intent);
        } catch (Exception error) {
            Toast.makeText(requireContext(), "No se pudo preparar el acceso al juego: " + error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void ensureContainer(java.util.function.Consumer<Container> callback) {
        ContainerManager manager = new ContainerManager(requireContext());
        ArrayList<Container> existing = manager.getContainers();
        for (Container candidate : existing) {
            if ("The Evil Within 2".equalsIgnoreCase(candidate.getName())) {
                applyFixedComponents(candidate);
                callback.accept(candidate);
                return;
            }
        }
        try {
            ContentsManager contents = new ContentsManager(requireContext());
            JSONObject data = new JSONObject();
            data.put("name", "The Evil Within 2");
            data.put("wineVersion", ProtonPackageManager.DEFAULT_IDENTIFIER);
            data.put("screenSize", Container.DEFAULT_SCREEN_SIZE);
            data.put("envVars", Container.DEFAULT_ENV_VARS);
            data.put("graphicsDriver", Container.DEFAULT_GRAPHICS_DRIVER);
            data.put("graphicsDriverConfig", buildGraphicsDriverConfig());
            data.put("dxwrapper", "dxvk+vkd3d");
            data.put("dxwrapperConfig", Container.DEFAULT_DXWRAPPERCONFIG
                    .replace("version=" + com.winlator.cmod.core.DefaultVersion.DXVK, "version=2.6-2-gplasync")
                    .replace(",async=0,asyncCache=0", ",async=1,asyncCache=1"));
            data.put("audioDriver", Container.DEFAULT_AUDIO_DRIVER);
            data.put("emulator", "FEXCore");
            data.put("wincomponents", Container.DEFAULT_WINCOMPONENTS);
            data.put("drives", Container.DEFAULT_DRIVES);
            data.put("exclusiveXInput", true);
            data.put("forceSsbs", true);
            data.put("fexcoreVersion", "2611");
            data.put("fexcorePreset", com.winlator.cmod.fexcore.FEXCorePreset.INTERMEDIATE);
            manager.createContainerAsync(data, contents, created -> callback.accept(created));
        } catch (Exception error) {
            Toast.makeText(requireContext(), "Error preparando Proton/FEXCore: " + error.getMessage(), Toast.LENGTH_LONG).show();
            callback.accept(null);
        }
    }

    private String buildGraphicsDriverConfig() {
        String config = Container.DEFAULT_GRAPHICSDRIVERCONFIG;
        String driverId = DefaultComponentsInstaller.getInstalledTurnipDriverId(requireContext());
        if (driverId != null && !driverId.isEmpty())
            config = config.replace("version=;", "version=" + driverId + ";");
        return config;
    }

    private void applyFixedComponents(Container container) {
        container.setWineVersion(ProtonPackageManager.DEFAULT_IDENTIFIER);
        container.setFEXCoreVersion("2611");
        container.setEmulator("FEXCore");
        container.setFEXCorePreset(com.winlator.cmod.fexcore.FEXCorePreset.INTERMEDIATE);
        String selectedResolution = androidx.preference.PreferenceManager
                .getDefaultSharedPreferences(requireContext())
                .getString("tew2_resolution", "1280x720");
        container.setScreenSize(selectedResolution);
        String dx = container.getDXWrapperConfig();
        if (dx == null || dx.isEmpty()) dx = Container.DEFAULT_DXWRAPPERCONFIG;
        dx = dx.replace("version=" + com.winlator.cmod.core.DefaultVersion.DXVK, "version=2.6-2-gplasync")
                .replace(",async=0,asyncCache=0", ",async=1,asyncCache=1");
        container.setDXWrapper("dxvk+vkd3d");
        container.setDXWrapperConfig(dx);
        String driverId = DefaultComponentsInstaller.getInstalledTurnipDriverId(requireContext());
        if (driverId != null && !driverId.isEmpty()) {
            java.util.HashMap<String, String> cfg =
                    GraphicsDriverConfigDialog.parseGraphicsDriverConfig(container.getGraphicsDriverConfig());
            cfg.put("version", driverId);
            container.setGraphicsDriverConfig(GraphicsDriverConfigDialog.toGraphicsDriverConfig(cfg));
        }
        container.saveData();
    }

    private void openDriverSettings(View anchor) {
        ensureContainer(container -> {
            if (container == null || !isAdded()) return;
            android.widget.LinearLayout panel = new android.widget.LinearLayout(requireContext());
            panel.setOrientation(android.widget.LinearLayout.VERTICAL);
            panel.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            panel.setPadding(dp(12), dp(12), dp(12), dp(12));
            // Reuse the exact launcher artwork as the configuration window background.
            panel.setBackgroundColor(0x00000000);

            android.widget.Button driver = makeArtworkButton("DRIVER", "bt_driver.png");
            android.widget.Button booster = makeArtworkButton("POTENCIADOR", "bt_potenciador.png");
            android.widget.Button beta = makeArtworkButton("BETA", "bt_beta.png");
            android.widget.Button sensitivity = makeArtworkButton("SENSIBILIDAD", "bt_sensibilidad.png");
            android.widget.Button fps = makeArtworkButton("FPS", "bt_fps.png");
            fps.setContentDescription("Activar o desactivar contador FPS");
            android.widget.FrameLayout fpsControl = new android.widget.FrameLayout(requireContext());
            android.view.View fpsIndicator = new android.view.View(requireContext());
            android.widget.FrameLayout.LayoutParams fpsDotLp = new android.widget.FrameLayout.LayoutParams(
                    dp(15), dp(15), android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.LEFT);
            fpsDotLp.leftMargin = dp(18);
            fpsControl.addView(fps, new android.widget.FrameLayout.LayoutParams(-1, -1));
            fpsControl.addView(fpsIndicator, fpsDotLp);
            android.widget.Button controls = makeArtworkButton("CONTROLES", "bt_controles.png");
            controls.setTextSize(13);
            controls.setPadding(dp(10), dp(4), dp(10), dp(4));

            android.widget.LinearLayout rowOne = new android.widget.LinearLayout(requireContext());
            rowOne.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            android.widget.LinearLayout rowTwo = new android.widget.LinearLayout(requireContext());
            rowTwo.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            android.widget.LinearLayout.LayoutParams rowLp =
                    new android.widget.LinearLayout.LayoutParams(-1, dp(70));
            rowLp.topMargin = dp(6);
            panel.addView(rowOne, rowLp);
            android.widget.LinearLayout.LayoutParams rowTwoLp =
                    new android.widget.LinearLayout.LayoutParams(-1, dp(70));
            rowTwoLp.topMargin = dp(6);
            panel.addView(rowTwo, rowTwoLp);

            android.widget.LinearLayout.LayoutParams cellLp =
                    new android.widget.LinearLayout.LayoutParams(0, -1, 1f);
            android.widget.LinearLayout.LayoutParams cellRightLp =
                    new android.widget.LinearLayout.LayoutParams(0, -1, 1f);
            cellRightLp.leftMargin = dp(12);
            rowOne.addView(driver, cellLp);
            rowOne.addView(booster, cellRightLp);
            android.widget.LinearLayout.LayoutParams cellTwoLp =
                    new android.widget.LinearLayout.LayoutParams(0, -1, 1f);
            android.widget.LinearLayout.LayoutParams cellTwoRightLp =
                    new android.widget.LinearLayout.LayoutParams(0, -1, 1f);
            cellTwoRightLp.leftMargin = dp(12);
            rowTwo.addView(beta, cellTwoLp);
            // TEW2 controls are edited only from the in-game MENU, not this settings screen.
            controls.setVisibility(android.view.View.GONE);

            android.widget.LinearLayout rowThree = new android.widget.LinearLayout(requireContext());
            rowThree.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            android.widget.LinearLayout.LayoutParams rowThreeLp =
                    new android.widget.LinearLayout.LayoutParams(-1, dp(62));
            rowThreeLp.topMargin = dp(6);
            panel.addView(rowThree, rowThreeLp);
            android.widget.LinearLayout.LayoutParams sensitivityLp =
                    new android.widget.LinearLayout.LayoutParams(0, -1, 1f);
            rowThree.addView(sensitivity, sensitivityLp);
            android.widget.LinearLayout.LayoutParams fpsLp =
                    new android.widget.LinearLayout.LayoutParams(0, -1, 1f);
            fpsLp.leftMargin = dp(12);
            rowThree.addView(fpsControl, fpsLp);
            controls.setOnClickListener(v -> {
                com.winlator.cmod.inputcontrols.InputControlsManager controlsManager =
                        new com.winlator.cmod.inputcontrols.InputControlsManager(requireContext());
                ArrayList<com.winlator.cmod.inputcontrols.ControlsProfile> profiles =
                        controlsManager.getProfiles(true);
                com.winlator.cmod.inputcontrols.ControlsProfile selectedProfile = null;
                int selectedIndex = -1;
                for (int i = 0; i < profiles.size(); i++) {
                    if (profiles.get(i).id == 3 ||
                            "control_the_evil2".equalsIgnoreCase(profiles.get(i).getName())) {
                        selectedProfile = profiles.get(i);
                        selectedProfile.setName("control_the_evil2");
                        selectedProfile.save();
                        selectedIndex = i;
                        break;
                    }
                }
                if (selectedProfile == null) {
                    Toast.makeText(requireContext(), "No se encontró el perfil táctil de The Evil Within 2.", Toast.LENGTH_LONG).show();
                    return;
                }
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext()).edit().putInt("selected_profile_index", selectedIndex).apply();
                Intent editorIntent = new Intent(requireContext(), TheEvilWithin2ControlsEditorActivity.class);
                editorIntent.putExtra("profile_id", selectedProfile.id);
                startActivity(editorIntent);
            });

            android.widget.Button resolution = makeArtworkButton("RESOLUCIÓN", "bt_resolucion.png");
            resolution.setContentDescription("Cambiar resolución de pantalla");
            android.widget.LinearLayout.LayoutParams resolutionLp =
                    new android.widget.LinearLayout.LayoutParams(-1, dp(58));
            resolutionLp.topMargin = dp(8);
            panel.addView(resolution, resolutionLp);
            resolution.setOnClickListener(v -> {
                String[] choices = {"1280x720", "1680x720", "1260x540"};
                android.content.SharedPreferences resolutionPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());
                String current = resolutionPrefs.getString("tew2_resolution", "1280x720");
                int selected = java.util.Arrays.asList(choices).indexOf(current);
                android.app.AlertDialog resolutionDialog = new android.app.AlertDialog.Builder(requireContext())
                        .setTitle("Resolución")
                        .setSingleChoiceItems(choices, Math.max(0, selected), (dialog, which) -> {
                            String chosen = choices[which];
                            container.setScreenSize(chosen);
                            container.saveData();
                            resolutionPrefs.edit().putString("tew2_resolution", chosen).apply();
                            dialog.dismiss();
                            Toast.makeText(requireContext(),
                                    "Resolución " + chosen + " guardada. Se aplicará al iniciar el juego.",
                                    Toast.LENGTH_LONG).show();
                        })
                        .setNegativeButton("Cerrar", null)
                        .create();
                resolutionDialog.setOnShowListener(ignored -> {
                    if (resolutionDialog.getWindow() != null) {
                        resolutionDialog.getWindow().setBackgroundDrawable(loadArtwork("ft_fondo.jpg"));
                        resolutionDialog.getWindow().setLayout(
                                (int)(getResources().getDisplayMetrics().widthPixels * 0.78f),
                                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                    }
                });
                resolutionDialog.show();
                if (resolutionDialog.getWindow() != null) {
                    resolutionDialog.getWindow().setBackgroundDrawable(loadArtwork("ft_fondo.jpg"));
                    resolutionDialog.getWindow().setLayout(
                            (int)(getResources().getDisplayMetrics().widthPixels * 0.78f),
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                }
            });

            android.widget.LinearLayout saveActions = new android.widget.LinearLayout(requireContext());
            saveActions.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            saveActions.setGravity(android.view.Gravity.CENTER);
            android.widget.Button exportSave = makeArtworkButton("EXPORTAR PARTIDA", "bt_exportar_partida.png");
            android.widget.Button importSave = makeArtworkButton("IMPORTAR PARTIDA", "bt_importar_partida.png");
            android.widget.LinearLayout.LayoutParams saveActionLp =
                    new android.widget.LinearLayout.LayoutParams(0, dp(50), 1f);
            saveActionLp.topMargin = dp(10);
            saveActions.addView(exportSave, saveActionLp);
            android.widget.LinearLayout.LayoutParams importActionLp =
                    new android.widget.LinearLayout.LayoutParams(0, dp(50), 1f);
            importActionLp.leftMargin = dp(12);
            importActionLp.topMargin = dp(10);
            saveActions.addView(importSave, importActionLp);
            panel.addView(saveActions, new android.widget.LinearLayout.LayoutParams(-1, dp(54)));
            exportSave.setOnClickListener(v -> {
                activeSaveShortcut = createSaveShortcut(container);
                if (activeSaveShortcut == null) return;
                saveExportPicker.launch("The-Evil-Within-2-save.zip");
            });
            importSave.setOnClickListener(v -> {
                activeSaveShortcut = createSaveShortcut(container);
                if (activeSaveShortcut == null) return;
                saveImportPicker.launch(new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
            });

            android.widget.ScrollView scroll = new android.widget.ScrollView(requireContext());
            scroll.setFillViewport(false);
            scroll.setClipToPadding(false);
            scroll.setVerticalScrollBarEnabled(true);
            scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            scroll.setPadding(dp(6), dp(6), dp(6), dp(8));
            scroll.setBackgroundColor(0x00000000);
            scroll.addView(panel, new android.widget.ScrollView.LayoutParams(-1, -2));

            FrameLayout settingsRoot = new FrameLayout(requireContext());
            ImageView settingsBackground = new ImageView(requireContext());
            settingsBackground.setImageDrawable(loadArtwork("cf_fondo.png"));
            settingsBackground.setScaleType(ImageView.ScaleType.CENTER_CROP);
            settingsRoot.setBackgroundColor(android.graphics.Color.BLACK);
            settingsRoot.addView(settingsBackground, new FrameLayout.LayoutParams(-1, -1));
            View settingsShade = new View(requireContext());
            settingsShade.setBackgroundColor(0x0806090D);
            settingsRoot.addView(settingsShade, new FrameLayout.LayoutParams(-1, -1));
            settingsRoot.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

            android.app.AlertDialog settings = new android.app.AlertDialog.Builder(requireContext())
                    .setView(settingsRoot).create();
            settings.setOnShowListener(d -> {
                if (settings.getWindow() != null) {
                    // Keep the dialog window transparent so cf_fondo.png remains visible
                    // across the complete configuration surface (no opaque grey frame).
                    settings.getWindow().setBackgroundDrawable(
                            new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
                    settings.getWindow().getDecorView().setBackgroundColor(android.graphics.Color.TRANSPARENT);
                    settings.getWindow().getDecorView().setPadding(0, 0, 0, 0);
                    int width = (int) (getResources().getDisplayMetrics().widthPixels * 0.90f);
                    int height = (int) (getResources().getDisplayMetrics().heightPixels * 0.88f);
                    settings.getWindow().setGravity(android.view.Gravity.CENTER);
                    settings.getWindow().setLayout(width, height);
                }
            });

            driver.setOnClickListener(v -> {
                android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(requireContext())
                        .setTitle("DRIVER GRÁFICO")
                        .setMessage("El driver gráfico está configurado para este juego.")
                        .setPositiveButton("Continuar", (d, which) -> d.dismiss())
                        .create();
                dialog.setOnShowListener(d -> {
                    if (dialog.getWindow() != null) {
                        dialog.getWindow().setBackgroundDrawable(
                                new android.graphics.drawable.ColorDrawable(0xFF34363B));
                        dialog.getWindow().setLayout(
                                (int) (getResources().getDisplayMetrics().widthPixels * 0.78f),
                                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                    }
                });
                dialog.show();
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawable(
                            new android.graphics.drawable.ColorDrawable(0xFF34363B));
                    dialog.getWindow().setLayout(
                            (int) (getResources().getDisplayMetrics().widthPixels * 0.78f),
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                }
            });

            android.content.SharedPreferences prefs =
                    androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());
            booster.setOnClickListener(v -> {
                String[] modes = {"Medio", "Performance", "Máximo"};
                String selected = prefs.getString("tew2_performance_preset", "intermediate");
                int checked = "maximum".equals(selected) ? 2 : ("performance".equals(selected) ? 1 : 0);
                new android.app.AlertDialog.Builder(requireContext())
                        .setTitle("Potenciador")
                        .setSingleChoiceItems(modes, checked, (dialog, which) -> {
                            String box = which == 0
                                    ? com.winlator.cmod.box64.Box64Preset.INTERMEDIATE
                                    : com.winlator.cmod.box64.Box64Preset.PERFORMANCE;
                            String fex = which == 0
                                    ? com.winlator.cmod.fexcore.FEXCorePreset.INTERMEDIATE
                                    : (which == 1 ? com.winlator.cmod.fexcore.FEXCorePreset.PERFORMANCE
                                            : com.winlator.cmod.fexcore.FEXCorePreset.EXTREME);
                            prefs.edit()
                                    .putString("tew2_performance_preset",
                                            which == 0 ? "intermediate" : (which == 1 ? "performance" : "maximum"))
                                    .putString("box64_preset", box)
                                    .putString("fexcore_preset", fex)
                                    .apply();
                            dialog.dismiss();
                        })
                        .setNegativeButton("Cerrar", null)
                        .show();
            });

            beta.setOnClickListener(v -> showBetaRendererDialog(prefs));

            sensitivity.setOnClickListener(v -> {
                int current = prefs.getInt("tew2_touch_sensitivity", 100);
                android.widget.LinearLayout content = new android.widget.LinearLayout(requireContext());
                content.setOrientation(android.widget.LinearLayout.VERTICAL);
                content.setPadding(dp(24), dp(18), dp(24), dp(8));
                TextView value = new TextView(requireContext());
                value.setText(current + "%");
                value.setTextColor(android.graphics.Color.WHITE);
                value.setTextSize(18);
                value.setGravity(android.view.Gravity.CENTER);
                android.widget.SeekBar seek = new android.widget.SeekBar(requireContext());
                seek.setMax(150);
                seek.setProgress(Math.max(0, Math.min(150, current - 50)));
                seek.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(android.widget.SeekBar bar, int progress, boolean fromUser) {
                        value.setText((progress + 50) + "%");
                    }
                    @Override public void onStartTrackingTouch(android.widget.SeekBar bar) {}
                    @Override public void onStopTrackingTouch(android.widget.SeekBar bar) {}
                });
                content.addView(value, new android.widget.LinearLayout.LayoutParams(-1, -2));
                content.addView(seek, new android.widget.LinearLayout.LayoutParams(-1, -2));
                new android.app.AlertDialog.Builder(requireContext())
                        .setTitle("Sensibilidad táctil")
                        .setView(content)
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Guardar", (dialog, which) ->
                                prefs.edit().putInt("tew2_touch_sensitivity", seek.getProgress() + 50).apply())
                        .show();
            });

            boolean fpsEnabled = prefs.getBoolean("tew2_fps_enabled", false);
            updateFpsIndicator(fpsIndicator, fpsEnabled);
            fps.setOnClickListener(v -> {
                boolean enabled = !prefs.getBoolean("tew2_fps_enabled", false);
                prefs.edit().putBoolean("tew2_fps_enabled", enabled).apply();
                updateFpsIndicator(fpsIndicator, enabled);
            });
            settings.show();
            if (settings.getWindow() != null) {
                settings.getWindow().getDecorView().setPadding(0, 0, 0, 0);
                int width = (int) (getResources().getDisplayMetrics().widthPixels * 0.90f);
                int height = (int) (getResources().getDisplayMetrics().heightPixels * 0.88f);
                settings.getWindow().setGravity(android.view.Gravity.CENTER);
                settings.getWindow().setLayout(width, height);
            }
        });
    }

        private com.winlator.cmod.container.Shortcut createSaveShortcut(Container container) {
        try {
            File desktop = container.getDesktopDir();
            if (!desktop.isDirectory() && !desktop.mkdirs()) throw new java.io.IOException("No se pudo acceder al contenedor");
            File shortcutFile = new File(desktop, "The Evil Within 2.desktop");
            if (!shortcutFile.isFile()) {
                String content = "[Desktop Entry]\nName=The Evil Within 2\nExec=wine \"F:\\TEW2.exe\"\nType=Application\nStartupWMClass=EvilWithin2\n\n[Extra Data]\nhideCursor=1\ndisableMouse=1\nsimTouchScreen=1\n";
                try (FileOutputStream output = new FileOutputStream(shortcutFile)) {
                    output.write(content.getBytes(StandardCharsets.UTF_8));
                }
                FileUtils.chmod(shortcutFile, 0755);
            }
            com.winlator.cmod.container.Shortcut shortcut = new com.winlator.cmod.container.Shortcut(container, shortcutFile);
            String saveFolder = "Users/" + com.winlator.cmod.xenvironment.ImageFs.USER
                    + "/Saved Games/TangoGameworks/The Evil Within 2/base/savegame";
            com.winlator.cmod.core.GameSaveManager.setLocations(shortcut, saveFolder, "");
            return shortcut;
        } catch (Exception error) {
            Toast.makeText(requireContext(), "No se pudo preparar la carpeta de partidas: " + error.getMessage(), Toast.LENGTH_LONG).show();
            return null;
        }
    }

    private void exportGameSave(Uri destination) {
        final com.winlator.cmod.container.Shortcut shortcut = activeSaveShortcut;
        if (shortcut == null) return;
        final android.content.Context appContext = requireContext().getApplicationContext();
        Toast.makeText(requireContext(), "Preparando exportación…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            com.winlator.cmod.core.GameSaveManager.BackupResult backup =
                    com.winlator.cmod.core.GameSaveManager.backup(shortcut, false);
            String error = backup.error;
            boolean copied = false;
            if (backup.ok && backup.path != null) {
                try (FileInputStream input = new FileInputStream(backup.path);
                     OutputStream output = appContext.getContentResolver().openOutputStream(destination, "wt")) {
                    if (output == null) throw new java.io.IOException("No se pudo abrir el archivo de destino");
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
                    output.flush();
                    copied = true;
                } catch (Exception e) { error = e.getMessage(); }
            }
            final boolean success = copied;
            final String message = success ? "Partida exportada correctamente." :
                    "No se pudo exportar la partida: " + (error == null ? "no se encontraron archivos de guardado" : error);
            if (isAdded()) requireActivity().runOnUiThread(() ->
                    Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show());
        }).start();
    }

    private void importGameSave(Uri source) {
        final com.winlator.cmod.container.Shortcut shortcut = activeSaveShortcut;
        if (shortcut == null) return;
        final android.content.Context appContext = requireContext().getApplicationContext();
        Toast.makeText(requireContext(), "Importando partida…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            File archive = new File(appContext.getCacheDir(), "tew2-import-" + System.currentTimeMillis() + ".zip");
            String error = null;
            boolean success = false;
            int restored = 0;
            try (InputStream input = appContext.getContentResolver().openInputStream(source);
                 FileOutputStream output = new FileOutputStream(archive)) {
                if (input == null) throw new java.io.IOException("No se pudo leer el ZIP seleccionado");
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            } catch (Exception e) { error = e.getMessage(); }

            if (error == null) {
                // Preserve the current progress before replacing any save files.
                com.winlator.cmod.core.GameSaveManager.backup(shortcut, false);
                com.winlator.cmod.core.GameSaveManager.RestoreResult result =
                        com.winlator.cmod.core.GameSaveManager.restoreArchiveToCustomFolder(shortcut, archive);
                success = result.ok;
                restored = result.fileCount;
                error = result.error;
            }
            archive.delete();
            final boolean done = success;
            final int count = restored;
            final String message = done ? "Partida importada. Archivos restaurados: " + count :
                    "No se pudo importar la partida: " + (error == null ? "archivo ZIP inválido" : error);
            if (isAdded()) requireActivity().runOnUiThread(() ->
                    Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show());
        }).start();
    }

    private void showBetaRendererDialog(android.content.SharedPreferences prefs) {
        String[] labels = {"X1", "PFx2"};
        String[] values = {"x1", "pfx2"};
        String saved = prefs.getString("tew2_beta_renderer", "x1");
        int checked = "pfx2".equals(saved) ? 1 : 0;
        new android.app.AlertDialog.Builder(requireContext())
                .setTitle("Beta")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    prefs.edit().putString("tew2_beta_renderer", values[which]).apply();
                    dialog.dismiss();
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void updateFpsIndicator(View indicator, boolean enabled) {
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(enabled ? 0xFF36D65A : 0xFFE33A3A);
        dot.setStroke(dp(1), enabled ? 0xFFB8FFC5 : 0xFFFFB6B6);
        indicator.setBackground(dot);
        indicator.setElevation(dp(3));
        indicator.setContentDescription(enabled ? "FPS activado" : "FPS desactivado");
    }

    private Button makeButton(String text) {
        Button button = new Button(requireContext());
        button.setText(text);
        button.setTextColor(0xFFF5F1E8);
        button.setTextSize(15);
        button.setTypeface(null, android.graphics.Typeface.BOLD);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(18), dp(10), dp(18), dp(10));
        android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF501216, 0xFF8F2027, 0xFF501216});
        face.setCornerRadius(dp(18));
        face.setStroke(dp(1), 0xFFB58A45);
        button.setBackground(face);
        button.setElevation(dp(3));
        return button;
    }

    /** Button whose touchable area follows the non-transparent silhouette of its PNG. */
    private static final class PngShapeButton extends Button {
        private android.graphics.Bitmap hitMask;
        private boolean trackingInside;

        PngShapeButton(android.content.Context context) { super(context); }

        void setHitMask(android.graphics.Bitmap bitmap) { hitMask = bitmap; }

        private boolean isOnArtwork(float x, float y) {
            if (hitMask == null || getWidth() <= 0 || getHeight() <= 0) return true;
            int px = Math.max(0, Math.min(hitMask.getWidth() - 1,
                    (int)(x * hitMask.getWidth() / getWidth())));
            int py = Math.max(0, Math.min(hitMask.getHeight() - 1,
                    (int)(y * hitMask.getHeight() / getHeight())));
            return android.graphics.Color.alpha(hitMask.getPixel(px, py)) >= 96;
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent event) {
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                trackingInside = isOnArtwork(event.getX(), event.getY());
                if (!trackingInside) return false;
                return super.onTouchEvent(event);
            }
            if (!trackingInside) return false;
            if ((action == android.view.MotionEvent.ACTION_MOVE ||
                    action == android.view.MotionEvent.ACTION_UP) &&
                    !isOnArtwork(event.getX(), event.getY())) {
                trackingInside = false;
                android.view.MotionEvent cancel = android.view.MotionEvent.obtain(event);
                cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                super.onTouchEvent(cancel);
                cancel.recycle();
                return true;
            }
            boolean handled = super.onTouchEvent(event);
            if (action == android.view.MotionEvent.ACTION_UP ||
                    action == android.view.MotionEvent.ACTION_CANCEL) trackingInside = false;
            return handled;
        }
    }

    private Button makeArtworkButton(String fallbackText, String assetName) {
        PngShapeButton button = new PngShapeButton(requireContext());
        button.setText(fallbackText);
        button.setTextColor(0xFFFFFFFF);
        button.setTextSize(13);
        button.setAllCaps(false);
        android.graphics.Bitmap artwork = loadButtonArtwork(assetName);
        if (artwork != null) {
            button.setText("");
            button.setBackground(new BitmapDrawable(getResources(), artwork));
            button.setHitMask(artwork);
            button.setPadding(0, 0, 0, 0);
            // Do not apply a rounded-rectangle outline: the PNG alpha channel is the hitbox.
            button.setClipToOutline(false);
        } else {
            button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF8E171B));
        }
        return button;
    }

    @Nullable private android.graphics.Bitmap loadButtonArtwork(String assetName) {
        try (InputStream input = requireContext().getAssets().open("app_image/" + assetName)) {
            android.graphics.Bitmap source = BitmapFactory.decodeStream(input);
            if (source == null) return null;
            // Crop the same transparent border used by the displayed artwork and hit mask.
            // The button PNGs contain large transparent top/bottom margins. Crop to a
            // centered 2.9:1 artwork window so the actual metal button fills its
            // hit area without being flattened into a thin strip.
            int width = source.getWidth();
            int height = Math.min(source.getHeight(), Math.round(width / 2.9f));
            int cropX = Math.max(0, (source.getWidth() - width) / 2);
            int cropY = Math.max(0, (source.getHeight() - height) / 2);
            android.graphics.Bitmap cropped = android.graphics.Bitmap.createBitmap(
                    source, cropX, cropY, width, height);
            if (cropped != source) source.recycle();

            // TEW2 main actions use a clipped industrial/octagonal silhouette:
            // all four corners are cut diagonally while the center remains wide.
            android.graphics.Bitmap beveled = android.graphics.Bitmap.createBitmap(
                    cropped.getWidth(), cropped.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(beveled);
            android.graphics.Paint maskPaint = new android.graphics.Paint(
                    android.graphics.Paint.ANTI_ALIAS_FLAG);
            android.graphics.Path bevel = new android.graphics.Path();
            float w = cropped.getWidth();
            float h = cropped.getHeight();
            float cutX = Math.max(12f, w * 0.075f);
            float cutY = Math.max(8f, h * 0.20f);
            bevel.moveTo(cutX, 0f);
            bevel.lineTo(w - cutX, 0f);
            bevel.lineTo(w, cutY);
            bevel.lineTo(w, h - cutY);
            bevel.lineTo(w - cutX, h);
            bevel.lineTo(cutX, h);
            bevel.lineTo(0f, h - cutY);
            bevel.lineTo(0f, cutY);
            bevel.close();
            canvas.drawPath(bevel, maskPaint);
            maskPaint.setXfermode(new android.graphics.PorterDuffXfermode(
                    android.graphics.PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(cropped, 0f, 0f, maskPaint);
            cropped.recycle();
            return beveled;
        } catch (Exception ignored) {
            return null;
        }
    }

    @Nullable private Drawable loadArtwork(String assetName) {
        try (InputStream input = requireContext().getAssets().open("app_image/" + assetName)) {
            android.graphics.Bitmap bitmap = BitmapFactory.decodeStream(input);
            if (bitmap == null) return null;
            return new BitmapDrawable(getResources(), bitmap);
        } catch (Exception ignored) {
            return null;
        }
    }

    private LinearLayout.LayoutParams buttonParams() {
        return new LinearLayout.LayoutParams(-1, dp(78));
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void showStatus(String value) { if (status != null) status.setText(value); }
}
