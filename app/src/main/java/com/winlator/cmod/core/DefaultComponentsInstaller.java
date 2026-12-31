package com.winlator.cmod.core;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import com.winlator.cmod.contents.ContentProfile;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.contents.Downloader;
import com.winlator.cmod.contents.RemoteDriverCatalog;
import com.winlator.cmod.xenvironment.ImageFs;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.container.Shortcut;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Silently prepares the fixed TEW2 runtime using Winlator-Ludashi's native installers. */
public final class DefaultComponentsInstaller {
    private static final String TAG = "DefaultComponents";
    private static final String DXVK_VERSION = "2.6-2-gplasync";
    private static final String FEXCORE_VERSION = "2611";
    private static final String TURNIP_TOKEN = "Turnip_Gen8_V41";
    private static final String PROFILES_URL = ContentsManager.REMOTE_PROFILES;
    private static final String PREFS = "tew2_launcher";
    private static final String DRIVER_PREF = "turnip_gen8_v41_driver_id";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);

    private DefaultComponentsInstaller() {}

    public interface ProgressListener {
        void onProgress(int progress);
        void onFinished();
    }

    public static void ensureInstalled(Context context) {
        ensureInstalled(context, null);
    }

    public static void ensureInstalled(Context context, ProgressListener listener) {
        Context app = context.getApplicationContext();
        if (!ImageFs.find(app).isValid() || !RUNNING.compareAndSet(false, true)) {
            if (listener != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(listener::onFinished);
            return;
        }
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        WORKER.execute(() -> {
            try {
                ensureProton(app, listener, main);
                if (listener != null) main.post(() -> listener.onProgress(68));
                ContentsManager manager = new ContentsManager(app);
                String catalog = Downloader.downloadString(PROFILES_URL);
                if (catalog == null || catalog.isEmpty()) {
                    Log.e(TAG, "Unable to load Winlator component catalog");
                    return;
                }
                manager.setRemoteProfiles(catalog);
                ensureCatalogComponent(app, manager, ContentProfile.ContentType.CONTENT_TYPE_DXVK, DXVK_VERSION);
                if (listener != null) main.post(() -> listener.onProgress(80));
                ensureCatalogComponent(app, manager, ContentProfile.ContentType.CONTENT_TYPE_FEXCORE, FEXCORE_VERSION);
                if (listener != null) main.post(() -> listener.onProgress(90));
                ensureTurnipDriver(app);
                if (listener != null) main.post(() -> listener.onProgress(100));
            } catch (Exception error) {
                Log.e(TAG, "Unable to prepare default components", error);
            } finally {
                RUNNING.set(false);
                if (listener != null) main.post(listener::onFinished);
            }
        });
    }

    private static void ensureProton(Context context, ProgressListener listener, android.os.Handler main) {
        String identifier = ProtonPackageManager.DEFAULT_IDENTIFIER;
        if (ProtonPackageManager.isInstalled(context, identifier)) return;
        ProtonPackageManager.PackageInfo info = ProtonPackageManager.getPackage(identifier);
        if (info == null) {
            Log.e(TAG, "Missing package metadata for " + identifier);
            return;
        }
        File archive = new File(context.getCacheDir(), info.fileName + ".download");
        try {
            if (!ProtonPackageManager.downloadPackage(info, archive, value -> {
                if (listener != null) main.post(() -> listener.onProgress(60 + Math.max(0, Math.min(100, value)) * 8 / 100));
            })) {
                Log.e(TAG, "Proton download or checksum verification failed");
                return;
            }
            if (!ProtonPackageManager.installPackage(context, identifier, archive))
                Log.e(TAG, "Proton archive installation failed");
            else Log.i(TAG, identifier + " installed");
        } finally {
            if (archive.exists()) archive.delete();
        }
    }

    private static void ensureCatalogComponent(Context context, ContentsManager manager,
            ContentProfile.ContentType type, String version) {
        manager.syncContents();
        for (ContentProfile profile : manager.getInstalledProfiles(type)) {
            if (version.equalsIgnoreCase(profile.verName)) {
                Log.i(TAG, type + " " + version + " already installed");
                return;
            }
        }

        ContentProfile remote = null;
        List<ContentProfile> profiles = manager.getProfiles(type);
        if (profiles != null) for (ContentProfile profile : profiles) {
            if (version.equalsIgnoreCase(profile.verName) && profile.remoteUrl != null) {
                remote = profile;
                break;
            }
        }
        if (remote == null) {
            Log.e(TAG, type + " " + version + " not found in Winlator component catalog");
            return;
        }

        File archive = new File(context.getCacheDir(), type.toString().toLowerCase() + "-" + version + ".wcp");
        try {
            if (!Downloader.downloadFile(remote.remoteUrl, archive)) {
                Log.e(TAG, "Download failed for " + type + " " + version);
                return;
            }

            AtomicReference<ContentProfile> extracted = new AtomicReference<>();
            AtomicReference<ContentsManager.InstallFailedReason> extractError = new AtomicReference<>();
            manager.extraContentFile(Uri.fromFile(archive), new ContentsManager.OnInstallFinishedCallback() {
                @Override public void onFailed(ContentsManager.InstallFailedReason reason, Exception error) {
                    extractError.set(reason);
                    if (error != null) Log.e(TAG, "Package validation failed", error);
                }
                @Override public void onSucceed(ContentProfile profile) { extracted.set(profile); }
            });

            ContentProfile profile = extracted.get();
            if (profile == null || extractError.get() != null || profile.type != type
                    || !version.equalsIgnoreCase(profile.verName)) {
                Log.e(TAG, "Package did not pass profile validation for " + type + " " + version
                        + ": " + extractError.get());
                ContentsManager.cleanTmpDir(context);
                return;
            }
            if (!manager.getUnTrustedContentFiles(profile).isEmpty()) {
                Log.e(TAG, "Package contains targets outside the trusted " + type + " file list");
                ContentsManager.cleanTmpDir(context);
                return;
            }

            AtomicBoolean installed = new AtomicBoolean(false);
            AtomicReference<ContentsManager.InstallFailedReason> installError = new AtomicReference<>();
            manager.finishInstallContent(profile, new ContentsManager.OnInstallFinishedCallback() {
                @Override public void onFailed(ContentsManager.InstallFailedReason reason, Exception error) {
                    installError.set(reason);
                    if (reason == ContentsManager.InstallFailedReason.ERROR_EXIST) installed.set(true);
                    if (error != null) Log.e(TAG, "Install failed for " + type, error);
                }
                @Override public void onSucceed(ContentProfile installedProfile) { installed.set(true); }
            });
            if (installed.get()) Log.i(TAG, type + " " + version + " installed and registered");
            else Log.e(TAG, "Install did not complete for " + type + ": " + installError.get());
        } finally {
            if (archive.exists()) archive.delete();
        }
    }

    private static void ensureTurnipDriver(Context context) {
        com.winlator.cmod.contents.AdrenotoolsManager manager =
                new com.winlator.cmod.contents.AdrenotoolsManager(context);
        String savedId = context.getSharedPreferences(PREFS, 0).getString(DRIVER_PREF, "");
        if (!savedId.isEmpty() && !manager.ensureDriverLibrary(savedId).isEmpty()
                && !manager.getDriverName(savedId).isEmpty()) {
            applyDefaultRendererDriver(context, savedId);
            Log.i(TAG, "Turnip Gen8 V41 already installed: " + savedId);
            return;
        }

        List<RemoteDriverCatalog.Entry> entries = RemoteDriverCatalog.load(context, true);
        RemoteDriverCatalog.Entry selected = null;
        for (RemoteDriverCatalog.Entry entry : entries) {
            String name = entry.name == null ? "" : entry.name;
            String normalizedName = name.toLowerCase().replace("_", "").replace("-", "").replace(" ", "");
            if (normalizedName.contains("turnipgen8v41")
                    && entry.repository != null && entry.repository.toLowerCase().contains("stevenmxz")) {
                selected = entry;
                break;
            }
        }
        if (selected == null) {
            Log.e(TAG, "Turnip Gen8 V41 package was not found in the configured StevenMXZ driver repositories");
            return;
        }

        String id = RemoteDriverCatalog.install(context, selected.url);
        if (id == null || id.isEmpty()) {
            Log.e(TAG, "Turnip Gen8 V41 installation failed");
            return;
        }
        String library = manager.ensureDriverLibrary(id);
        if (library == null || library.isEmpty()) {
            Log.e(TAG, "Turnip driver installed but its Vulkan library could not be verified");
            return;
        }
        context.getSharedPreferences(PREFS, 0).edit().putString(DRIVER_PREF, id).apply();
        applyDefaultRendererDriver(context, id);
        Log.i(TAG, "Turnip Gen8 V41 installed and registered: " + id);
    }

    private static void applyDefaultRendererDriver(Context context, String driverId) {
        ContainerManager containers = new ContainerManager(context);
        for (Container container : containers.getContainers()) {
            String current = container.getRendererDriverId();
            if (current == null || current.isEmpty() || "system".equalsIgnoreCase(current)) {
                container.setRendererDriverId(driverId);
                container.saveData();
            }
        }
        for (com.winlator.cmod.container.Shortcut shortcut : containers.loadShortcuts()) {
            String current = shortcut.getRendererDriverId();
            if (current == null || current.isEmpty() || "system".equalsIgnoreCase(current)) {
                shortcut.setRendererDriverId(driverId);
                shortcut.saveData();
            }
        }
    }

    public static String getInstalledTurnipDriverId(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, 0).getString(DRIVER_PREF, "");
    }
}