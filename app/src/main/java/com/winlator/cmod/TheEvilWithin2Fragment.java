package com.winlator.cmod;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.view.Gravity;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/** Minimal single-game front end. Runtime and graphics configuration remain Winlator-native. */
public final class TheEvilWithin2Fragment extends Fragment {
    private static final String PREFS = "tew2_launcher";
    private static final String KEY_GAME_DIR = "game_directory";
    private static final String[] EXE_NAMES = {"TEW2.exe", "EvilWithin2.exe"};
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
                showStatus("No se encontró TEW2.exe. Selecciona la carpeta correcta de The Evil Within 2.");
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
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(30), dp(24), dp(24));
        root.setBackgroundColor(0xFF000000);

        ImageView title = new ImageView(requireContext());
        title.setImageDrawable(loadArtwork("tew2_title.png"));
        title.setScaleType(ImageView.ScaleType.FIT_CENTER);
        title.setContentDescription("THE EVIL WITHIN 2");
        root.addView(title, new LinearLayout.LayoutParams(-1, dp(200)));

        status = new TextView(requireContext());
        status.setText("Selecciona la carpeta donde está instalado The Evil Within 2.");
        status.setTextColor(0xFFE0E0E0);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(16), dp(24), dp(16), dp(24));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, 0, 1);
        root.addView(status, statusParams);

        Button select = makeArtworkButton("SELECCIONAR CARPETA", "btn_seleccionar.png");
        select.setOnClickListener(v -> folderPicker.launch(null));
        root.addView(select, buttonParams());

        play = makeArtworkButton("JUGAR", "btn_jugar.png");
        play.setEnabled(false);
        play.setOnClickListener(v -> launchGame());
        LinearLayout.LayoutParams playParams = buttonParams();
        playParams.topMargin = dp(12);
        root.addView(play, playParams);

        Button settings = makeArtworkButton("CONFIGURACIÓN", "btn_configuracion.png");
        settings.setOnClickListener(v -> openDriverSettings(v));
        LinearLayout.LayoutParams settingsParams = buttonParams();
        settingsParams.topMargin = dp(12);
        root.addView(settings, settingsParams);

        restoreGameSelection();
        // Create the dedicated container silently in the background; it is never shown as a separate screen.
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
            panel.setPadding(dp(24), dp(30), dp(24), dp(24));
            panel.setBackgroundColor(android.graphics.Color.BLACK);

            TextView title = new TextView(requireContext());
            title.setText("CONFIGURACIÓN");
            title.setTextColor(android.graphics.Color.WHITE);
            title.setTextSize(24);
            title.setGravity(android.view.Gravity.CENTER);
            title.setPadding(0, 0, 0, dp(24));
            panel.addView(title, new android.widget.LinearLayout.LayoutParams(-1, -2));

            android.widget.Button driver = makeButton("DRIVER");
            android.widget.Button booster = makeButton("POTENCIADOR");
            android.widget.Button beta = makeButton("BETA");
            android.widget.Button sensitivity = makeButton("SENSIBILIDAD TÁCTIL");
            android.widget.Button fps = makeButton("FPS");
            for (android.widget.Button button : new android.widget.Button[]{driver, booster, beta, sensitivity, fps}) {
                android.widget.LinearLayout.LayoutParams lp =
                        new android.widget.LinearLayout.LayoutParams(-1, dp(58));
                lp.topMargin = dp(12);
                panel.addView(button, lp);
            }

            android.app.AlertDialog settings = new android.app.AlertDialog.Builder(requireContext())
                    .setView(panel).create();
            settings.setOnShowListener(d -> {
                if (settings.getWindow() != null) {
                    settings.getWindow().setBackgroundDrawable(
                            new android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK));
                    settings.getWindow().setLayout(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT);
                }
            });

            driver.setOnClickListener(v -> {
                TextView value = new TextView(requireContext());
                value.setTag(container.getGraphicsDriverConfig());
                GraphicsDriverConfigDialog driverDialog =
                        new GraphicsDriverConfigDialog(value, container.getGraphicsDriver(), value);
                driverDialog.show();
                driverDialog.setOnDismissListener(dismissed -> {
                    Object updated = value.getTag();
                    if (updated instanceof String) {
                        container.setGraphicsDriverConfig((String) updated);
                        container.saveData();
                    }
                });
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

            beta.setOnClickListener(v -> {
                String[] renderers = {"X1 (Vulkan)", "PFx2 (DisplayX)"};
                int checked = "pfx2".equals(prefs.getString("tew2_beta_renderer", "x1")) ? 1 : 0;
                new android.app.AlertDialog.Builder(requireContext())
                        .setTitle("Beta")
                        .setSingleChoiceItems(renderers, checked, (dialog, which) -> {
                            prefs.edit().putString("tew2_beta_renderer", which == 0 ? "x1" : "pfx2").apply();
                            dialog.dismiss();
                        })
                        .setNegativeButton("Cerrar", null)
                        .show();
            });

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

            fps.setText(prefs.getBoolean("tew2_fps_enabled", false) ? "FPS: ACTIVADO" : "FPS: DESACTIVADO");
            fps.setOnClickListener(v -> {
                boolean enabled = !prefs.getBoolean("tew2_fps_enabled", false);
                prefs.edit().putBoolean("tew2_fps_enabled", enabled).apply();
                fps.setText(enabled ? "FPS: ACTIVADO" : "FPS: DESACTIVADO");
            });
            settings.show();
            if (settings.getWindow() != null) settings.getWindow().setLayout(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT);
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

    private Button makeArtworkButton(String fallbackText, String assetName) {
        Button button = new Button(requireContext());
        button.setText(fallbackText);
        button.setTextColor(0xFFFFFFFF);
        button.setTextSize(13);
        button.setAllCaps(false);
        Drawable artwork = loadButtonArtwork(assetName);
        if (artwork != null) {
            button.setText("");
            button.setBackground(artwork);
            button.setPadding(0, 0, 0, 0);
            // Clip the artwork to a capsule silhouette (pill button).
            button.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                            view.getHeight() / 2.0f);
                }
            });
            button.setClipToOutline(true);
        } else {
            button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF8E171B));
        }
        return button;
    }

    @Nullable private Drawable loadButtonArtwork(String assetName) {
        try (InputStream input = requireContext().getAssets().open("app_image/" + assetName)) {
            android.graphics.Bitmap source = BitmapFactory.decodeStream(input);
            if (source == null) return null;
            // Trim the unused outer edge of the button artwork so the metal panel fills its view.
            int cropX = Math.max(1, Math.round(source.getWidth() * 0.035f));
            int cropY = Math.max(1, Math.round(source.getHeight() * 0.025f));
            int width = source.getWidth() - (cropX * 2);
            int height = source.getHeight() - (cropY * 2);
            android.graphics.Bitmap cropped = android.graphics.Bitmap.createBitmap(
                    source, cropX, cropY, width, height);
            if (cropped != source) source.recycle();
            return new BitmapDrawable(getResources(), cropped);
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
