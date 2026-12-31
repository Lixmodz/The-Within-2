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

        Button settings = makeArtworkButton("CONFIGURACIÓN", "btn_configuracion.png");
        settings.setOnClickListener(v -> openDriverSettings(v));
        right.addView(settings, new LinearLayout.LayoutParams(-1, 0, 0.28f));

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
            panel.setPadding(dp(22), dp(26), dp(22), dp(28));
            android.graphics.drawable.GradientDrawable panelBg = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xF20A0B10, 0xF20E1118, 0xF20A0B10});
            panelBg.setCornerRadius(dp(22));
            panel.setBackground(panelBg);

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
                        new android.widget.LinearLayout.LayoutParams(-1, dp(66));
                lp.topMargin = dp(14);
                panel.addView(button, lp);
            }

            android.widget.ScrollView scroll = new android.widget.ScrollView(requireContext());
            scroll.setFillViewport(true);
            scroll.setClipToPadding(false);
            scroll.setVerticalScrollBarEnabled(true);
            scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            scroll.setPadding(dp(8), dp(8), dp(8), dp(12));
            scroll.addView(panel, new android.widget.ScrollView.LayoutParams(-1, -2));

            android.app.AlertDialog settings = new android.app.AlertDialog.Builder(requireContext())
                    .setView(scroll).create();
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
                driverDialog.setTitle("DRIVER GRÁFICO");
                driverDialog.show();
                styleDriverDialog(driverDialog);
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

    private void showBetaRendererDialog(android.content.SharedPreferences prefs) {
        android.app.Dialog dialog = new android.app.Dialog(requireContext());
        android.widget.LinearLayout card = new android.widget.LinearLayout(requireContext());
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(22), dp(22), dp(18));
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setColor(0xFF171B24);
        surface.setCornerRadius(dp(24));
        surface.setStroke(dp(1), 0xFFB58A45);
        card.setBackground(surface);

        TextView heading = new TextView(requireContext());
        heading.setText("MODO BETA");
        heading.setTextColor(0xFFE5B85C);
        heading.setTextSize(20);
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(heading);

        TextView hint = new TextView(requireContext());
        hint.setText("Selecciona el modo de renderizado");
        hint.setTextColor(0xFFB8C0CC);
        hint.setTextSize(13);
        android.widget.LinearLayout.LayoutParams hintLp = new android.widget.LinearLayout.LayoutParams(-1, -2);
        hintLp.topMargin = dp(6);
        card.addView(hint, hintLp);

        android.widget.RadioGroup choices = new android.widget.RadioGroup(requireContext());
        choices.setOrientation(android.widget.RadioGroup.VERTICAL);
        choices.setPadding(0, dp(16), 0, dp(10));
        String saved = prefs.getString("tew2_beta_renderer", "x1");
        String[] labels = {"X1", "PFx2"};
        String[] values = {"x1", "pfx2"};
        for (int i = 0; i < labels.length; i++) {
            android.widget.RadioButton option = new android.widget.RadioButton(requireContext());
            option.setId(View.generateViewId());
            option.setText(labels[i]);
            option.setTextSize(17);
            option.setTextColor(0xFFF4F1EA);
            option.setButtonTintList(new android.content.res.ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                    new int[]{0xFFE5B85C, 0xFF8C96A5}));
            option.setTag(values[i]);
            option.setPadding(dp(8), dp(10), dp(8), dp(10));
            choices.addView(option, new android.widget.RadioGroup.LayoutParams(-1, -2));
            if (values[i].equals(saved)) choices.check(option.getId());
        }
        card.addView(choices);

        android.widget.LinearLayout actions = new android.widget.LinearLayout(requireContext());
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        android.widget.Button close = new android.widget.Button(requireContext());
        close.setText("CERRAR");
        close.setTextColor(0xFFE5B85C);
        close.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF303744));
        actions.addView(close);
        card.addView(actions);

        choices.setOnCheckedChangeListener((group, checkedId) -> {
            View selected = group.findViewById(checkedId);
            if (selected != null && selected.getTag() instanceof String) {
                prefs.edit().putString("tew2_beta_renderer", (String) selected.getTag()).apply();
            }
        });
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(card);
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(48), dp(420)),
                    android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(48), dp(420)),
                    android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void styleDriverDialog(GraphicsDriverConfigDialog dialog) {
        View content = dialog.getContentView();
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setColor(0xFF171B24);
        surface.setCornerRadius(dp(22));
        surface.setStroke(dp(1), 0xFFB58A45);
        content.setBackground(surface);
        styleDialogChildren(content);
        TextView title = content.findViewById(com.winlator.cmod.R.id.TVTitle);
        if (title != null) {
            title.setTextColor(0xFFE5B85C);
            title.setTextSize(19);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
        }
        View confirm = content.findViewById(com.winlator.cmod.R.id.BTConfirm);
        View cancel = content.findViewById(com.winlator.cmod.R.id.BTCancel);
        if (confirm instanceof android.widget.TextView) {
            ((android.widget.TextView) confirm).setTextColor(0xFF171B24);
            confirm.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFE5B85C));
        }
        if (cancel instanceof android.widget.TextView) {
            ((android.widget.TextView) cancel).setTextColor(0xFFE5B85C);
            cancel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF303744));
        }
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
    }

    private void styleDialogChildren(View view) {
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(0xFFF0F2F5);
        }
        if (view instanceof android.widget.Spinner) {
            view.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFE5B85C));
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) styleDialogChildren(group.getChildAt(i));
        }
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
