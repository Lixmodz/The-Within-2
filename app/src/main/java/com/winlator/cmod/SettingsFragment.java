package com.winlator.cmod;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.telecom.Call;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.collection.ArrayMap;
import androidx.compose.ui.platform.ComposeView;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;

import com.google.android.material.navigation.NavigationView;
import com.winlator.cmod.box64.Box64EditPresetDialog;
import com.winlator.cmod.box64.Box64Preset;
import com.winlator.cmod.box64.Box64PresetManager;
import com.winlator.cmod.contentdialog.ContentDialog;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.ArrayUtils;
import com.winlator.cmod.core.Callback;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.fexcore.FEXCoreEditPresetDialog;
import com.winlator.cmod.fexcore.FEXCorePreset;
import com.winlator.cmod.fexcore.FEXCorePresetManager;
import com.winlator.cmod.inputcontrols.ControlElement;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.midi.MidiManager;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.xenvironment.ImageFsInstaller;
import com.winlator.cmod.ui.settings.SettingChoice;
import com.winlator.cmod.ui.settings.SettingsCallbacks;
import com.winlator.cmod.ui.settings.SettingsComposeHost;
import com.winlator.cmod.ui.settings.SettingsModel;

import org.json.JSONArray;
import org.json.JSONException;
import org.w3c.dom.Text;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class SettingsFragment extends Fragment {
    public static final String DEFAULT_WINE_DEBUG_CHANNELS = "warn,err,fixme";
    public static final String DEFAULT_WINLATOR_PATH = Environment.getExternalStorageDirectory().getPath() + "/Winlator";
    public static final String DEFAULT_SHORTCUT_EXPORT_PATH = DEFAULT_WINLATOR_PATH + "/Shortcuts";
    private Callback<Uri> installSoundFontCallback;
    private PreloaderDialog preloaderDialog;
    private SharedPreferences preferences;

	// Disable or enable True Mouse Control
	private CheckBox cbCursorLock;
    // Disable or enable Xinput Processing
    private CheckBox cbXinputToggle;


    private CheckBox cbDarkMode;
    private ComposeView composeView;
    // The activity may retain one bounded data snapshot, never a screen. Worker retires when idle.
    private static final ThreadPoolExecutor SETTINGS_LOADER = new ThreadPoolExecutor(
            0, 1, 15L, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
    private final Handler settingsHandler = new Handler(Looper.getMainLooper());
    private Future<?> settingsLoad;
    private int settingsGeneration;
    boolean isDarkMode;

    private static final String ARG_LEGACY_SETTINGS = "legacy_settings";
    private static final int REQUEST_CODE_WINLATOR_PATH = 1002;
    private static final int REQUEST_CODE_SHORTCUT_EXPORT_PATH = 1003;
    private static final int REQUEST_CODE_INSTALL_SOUNDFONT = 1001;
    private static final int REQUEST_CODE_IMPORT_BOX64_PRESET = 1004;
    private static final int REQUEST_CODE_IMPORT_FEXCORE_PRESET = 1005;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(false);
        preloaderDialog = new PreloaderDialog(getActivity());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (isLegacyMode()) applyDynamicStylesRecursively(view);
        ((AppCompatActivity)getActivity()).getSupportActionBar().setTitle(R.string.settings);
    }



    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).setDetailMode(false);
        ((AppCompatActivity) requireActivity()).getSupportActionBar().setTitle(R.string.settings);
        if (getView() != null) getView().postDelayed(() -> {
            if (isResumed() && !isHidden()) refreshCompose();
        }, 150);
    }

    @Override
    public void onPause() {
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        ++settingsGeneration;
        if (settingsLoad != null) settingsLoad.cancel(true);
        settingsLoad = null;
        SETTINGS_LOADER.purge();
        composeView = null;
        super.onDestroyView();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        final Context context = requireContext();
        preferences = PreferenceManager.getDefaultSharedPreferences(context);
        // This dedicated launcher always uses its compact TEW2 settings screen.
            android.widget.LinearLayout panel = new android.widget.LinearLayout(context);
            panel.setOrientation(android.widget.LinearLayout.VERTICAL);
            panel.setPadding(24, 24, 24, 24);
            panel.setBackgroundColor(android.graphics.Color.BLACK);

            android.widget.Button driverButton = new android.widget.Button(context);
            driverButton.setText("Driver");
            panel.addView(driverButton, new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));

            android.widget.Button boosterButton = new android.widget.Button(context);
            boosterButton.setText("Potenciador");
            android.widget.LinearLayout.LayoutParams boosterParams = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            boosterParams.topMargin = 16;
            panel.addView(boosterButton, boosterParams);

            android.widget.Button betaButton = new android.widget.Button(context);
            betaButton.setText("Beta");
            android.widget.LinearLayout.LayoutParams betaParams = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            betaParams.topMargin = 16;
            panel.addView(betaButton, betaParams);

            driverButton.setOnClickListener(v -> {
                Context appContext = requireContext();
                AdrenotoolsManager driverManager = new AdrenotoolsManager(appContext);
                ArrayList<String> driverIds = driverManager.enumerateRendererDrivers();
                ArrayList<String> labels = new ArrayList<>();
                labels.add("System");
                for (String id : driverIds) {
                    if (!"System".equalsIgnoreCase(id) && !labels.contains(id)) {
                        String name = driverManager.getDriverName(id);
                        String version = driverManager.getDriverVersion(id);
                        String label = name.isEmpty() ? id : name + (version.isEmpty() ? "" : " (" + version + ")");
                        labels.add(label);
                    }
                }
                String[] displayNames = labels.toArray(new String[0]);
                String currentId = com.winlator.cmod.core.DefaultComponentsInstaller
                        .getInstalledTurnipDriverId(appContext);
                int selectedIndex = 0;
                for (int i = 1; i < labels.size(); i++) {
                    if (displayNames[i].contains(currentId) || driverIds.get(i - 1).equals(currentId)) {
                        selectedIndex = i;
                        break;
                    }
                }
                final int[] selected = {selectedIndex};
                new AlertDialog.Builder(requireContext())
                        .setTitle("Driver")
                        .setSingleChoiceItems(displayNames, selectedIndex, (dialog, which) -> selected[0] = which)
                        .setPositiveButton("Aplicar", (dialog, which) -> {
                            String driverId = selected[0] == 0 ? "system" : driverIds.get(selected[0] - 1);
                            ContainerManager manager = new ContainerManager(requireContext());
                            for (Container item : manager.getContainers()) {
                                item.setRendererDriverId(driverId);
                                item.saveData();
                            }
                            for (Shortcut item : manager.loadShortcuts()) {
                                item.setRendererDriverId(driverId);
                                item.saveData();
                            }
                            Toast.makeText(requireContext(), "Driver aplicado. Reinicia el juego para usarlo.", Toast.LENGTH_LONG).show();
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            });
            betaButton.setOnClickListener(v -> {
                String[] renderers = new String[]{"X1", "PFx2"};
                String selectedRenderer = preferences.getString("tew2_beta_renderer", "x1");
                int checkedRenderer = "pfx2".equals(selectedRenderer) ? 1 : 0;
                new AlertDialog.Builder(requireContext())
                        .setTitle("Beta")
                        .setSingleChoiceItems(renderers, checkedRenderer, (dialog, which) -> {
                            preferences.edit()
                                    .putString("tew2_beta_renderer", which == 0 ? "x1" : "pfx2")
                                    .apply();
                            dialog.dismiss();
                            Toast.makeText(requireContext(),
                                    which == 0 ? "X1 seleccionado" : "PFx2 seleccionado",
                                    Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Cerrar", null)
                        .show();
            });
            boosterButton.setOnClickListener(v -> {
                String[] modes = new String[]{"Medio", "Performance", "Máximo"};
                String selected = preferences.getString("tew2_performance_preset", "intermediate");
                int checked = "maximum".equals(selected) ? 2 : ("performance".equals(selected) ? 1 : 0);
                new AlertDialog.Builder(requireContext())
                        .setTitle("Potenciador")
                        .setSingleChoiceItems(modes, checked, (dialog, which) -> {
                            String preset = which == 0
                                    ? com.winlator.cmod.box64.Box64Preset.INTERMEDIATE
                                    : com.winlator.cmod.box64.Box64Preset.PERFORMANCE;
                            String fexPreset = which == 0
                                    ? com.winlator.cmod.fexcore.FEXCorePreset.INTERMEDIATE
                                    : (which == 1
                                            ? com.winlator.cmod.fexcore.FEXCorePreset.PERFORMANCE
                                            : com.winlator.cmod.fexcore.FEXCorePreset.EXTREME);
                            String mode = which == 0 ? "intermediate" : (which == 1 ? "performance" : "maximum");
                            preferences.edit()
                                    .putString("tew2_performance_preset", mode)
                                    .putString("box64_preset", preset)
                                    .putString("fexcore_preset", fexPreset)
                                    .apply();
                            dialog.dismiss();
                        })
                        .setNegativeButton("Aceptar", null)
                        .show();
            });
            panel.setGravity(android.view.Gravity.TOP);
            TextView heading = new TextView(context);
            heading.setText("Configuración");
            heading.setTextColor(android.graphics.Color.WHITE);
            heading.setTextSize(22);
            heading.setPadding(0, 0, 0, 20);
            panel.addView(heading, 0);
            return panel;
        
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (resultCode == Activity.RESULT_OK && data != null) {
            Uri uri = data.getData();

            if (uri != null) {

                SharedPreferences.Editor editor = preferences.edit();

                switch (requestCode) {

                    case REQUEST_CODE_WINLATOR_PATH:
                        // Save the selected URI as a string in SharedPreferences
                        editor.putString("winlator_path_uri", uri.toString());
                        editor.apply();

                        // Take persistable URI permission
                        try {
                            // Take persistable URI permission with explicit flags
                            requireContext().getContentResolver().takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            );
                        } catch (SecurityException e) {
                            AppUtils.showToast(getContext(), com.winlator.cmod.ui.UiStrings.get(com.winlator.cmod.R.string.ui_unable_to_take_persistable_permissions) + e.getMessage());
                        }

                        // Convert the URI to an absolute path and display it
                        String fullPath = FileUtils.getFilePathFromUri(getContext(), uri);

                        if (isLegacyMode() && getView() != null) {
                            TextView tvWinlatorPath = getView().findViewById(R.id.TVWinlatorPath);
                            tvWinlatorPath.setText(fullPath != null ? fullPath : uri.toString());
                        }
                        refreshCompose();
                        break;

                    case REQUEST_CODE_SHORTCUT_EXPORT_PATH:
                        editor.putString("shortcuts_export_path_uri", uri.toString());
                        editor.apply();

                        // Take persistable URI permission
                        try {
                            // Take persistable URI permission with explicit flags
                            requireContext().getContentResolver().takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            );
                        } catch (SecurityException e) {
                            AppUtils.showToast(getContext(), com.winlator.cmod.ui.UiStrings.get(com.winlator.cmod.R.string.ui_unable_to_take_persistable_permissions) + e.getMessage());
                        }

                        // Convert the URI to an absolute path and display it
                        String path = FileUtils.getFilePathFromUri(getContext(), uri);

                        if (isLegacyMode() && getView() != null) {
                            TextView tvShortcutExportPath = getView().findViewById(R.id.TVShortcutExportPath);
                            tvShortcutExportPath.setText(path != null ? path : uri.toString());
                        }
                        refreshCompose();
                        break;

                    // Case for installing a SoundFont
                    case REQUEST_CODE_INSTALL_SOUNDFONT:
                        if (installSoundFontCallback != null) {
                            try {
                                installSoundFontCallback.call(uri);
                            } catch (Exception e) {
                                AppUtils.showToast(getContext(), R.string.unable_to_install_soundfont);
                            } finally {
                                installSoundFontCallback = null;
                            }
                        }
                        break;

                    case REQUEST_CODE_IMPORT_BOX64_PRESET:
                        try {
                            InputStream is = requireActivity().getContentResolver().openInputStream(uri);
                            Box64PresetManager.importPreset("box64", requireContext(), is);
                            if (isLegacyMode() && getView() != null) {
                                Spinner spinner = getView().findViewById(R.id.SBox64Preset);
                                Box64PresetManager.loadSpinner("box64", spinner,
                                        preferences.getString("box64_preset", Box64Preset.COMPATIBILITY));
                            }
                            refreshCompose();
                        } catch (FileNotFoundException e) {
                        }
                        break;
                    case REQUEST_CODE_IMPORT_FEXCORE_PRESET:
                        try {
                            InputStream is = requireActivity().getContentResolver().openInputStream(uri);
                            FEXCorePresetManager.importPreset(requireContext(), is);
                            if (isLegacyMode() && getView() != null) {
                                Spinner spinner = getView().findViewById(R.id.SFEXCorePreset);
                                FEXCorePresetManager.loadSpinner(spinner,
                                        preferences.getString("fexcore_preset", FEXCorePreset.INTERMEDIATE));
                            }
                            refreshCompose();
                        } catch (FileNotFoundException e) {
                        }
                        break;
                        // Add future cases here for other request codes...
                    default:
                        break;
                }
            }
        }
    }

    private void moveFiles(File sourceDir, File targetDir) throws IOException {
        File[] files = sourceDir.listFiles();
        if (files != null) {
            for (File file : files) {
                File targetFile = new File(targetDir, file.getName());
                if (file.isDirectory()) {
                    if (!targetFile.exists()) {
                        targetFile.mkdirs();
                    }
                    moveFiles(file, targetFile); // Recursively move directory contents
                } else {
                    if (!file.renameTo(targetFile)) {
                        throw new IOException("Failed to move file: " + file.getAbsolutePath());
                    }
                }
            }
        }
        // Clear the temporary directory after moving
        FileUtils.clear(sourceDir);
    }
}
