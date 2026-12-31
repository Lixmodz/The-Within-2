package com.winlator.cmod.core;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import com.winlator.cmod.contents.ContentProfile;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.contents.Downloader;
import com.winlator.cmod.xenvironment.ImageFs;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Ensures the two TEW2 baseline components are present after the ImageFS is ready.
 * Uses Winlator's own package/profile installers so installed components remain
 * visible to the original container and DXVK configuration screens.
 */
public final class DefaultComponentsInstaller {
    private static final String TAG = "DefaultComponents";
    private static final String DXVK_VERSION = "2.6-2-gplasync";
    private static final String PROFILES_URL = ContentsManager.REMOTE_PROFILES;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);

    private DefaultComponentsInstaller() {}

    public static void ensureInstalled(Context context) {
        Context app = context.getApplicationContext();
        if (!ImageFs.find(app).isValid() || !RUNNING.compareAndSet(false, true)) return;
        WORKER.execute(() -> {
            try {
                ensureProton(app);
                ensureDxvk(app);
            } catch (Exception error) {
                Log.e(TAG, "Unable to prepare default components", error);
            } finally {
                RUNNING.set(false);
            }
        });
    }

    private static void ensureProton(Context context) {
        String identifier = ProtonPackageManager.DEFAULT_IDENTIFIER;
        if (ProtonPackageManager.isInstalled(context, identifier)) {
            Log.i(TAG, identifier + " already installed");
            return;
        }

        ProtonPackageManager.PackageInfo info = ProtonPackageManager.getPackage(identifier);
        if (info == null) {
            Log.e(TAG, "Missing package metadata for " + identifier);
            return;
        }

        File archive = new File(context.getCacheDir(), info.fileName + ".download");
        try {
            Log.i(TAG, "Downloading " + identifier);
            if (!ProtonPackageManager.downloadPackage(info, archive, null)) {
                Log.e(TAG, "Proton download or checksum verification failed");
                return;
            }
            if (!ProtonPackageManager.installPackage(context, identifier, archive)) {
                Log.e(TAG, "Proton archive installation failed");
                return;
            }
            Log.i(TAG, identifier + " installed");
        } finally {
            if (archive.exists()) archive.delete();
        }
    }

    private static void ensureDxvk(Context context) {
        ContentsManager manager = new ContentsManager(context);
        manager.syncContents();
        if (isDxvkInstalled(manager)) {
            Log.i(TAG, "DXVK " + DXVK_VERSION + " already installed");
            return;
        }

        String catalog = Downloader.downloadString(PROFILES_URL);
        if (catalog == null || catalog.isEmpty()) {
            Log.e(TAG, "Unable to load Winlator component catalog");
            return;
        }
        manager.setRemoteProfiles(catalog);
        List<ContentProfile> profiles = manager.getProfiles(ContentProfile.ContentType.CONTENT_TYPE_DXVK);
        if (profiles == null) {
            Log.e(TAG, "DXVK catalog is unavailable");
            return;
        }

        ContentProfile remote = null;
        for (ContentProfile profile : profiles) {
            if (DXVK_VERSION.equalsIgnoreCase(profile.verName) && profile.remoteUrl != null) {
                remote = profile;
                break;
            }
        }
        if (remote == null) {
            Log.e(TAG, "DXVK " + DXVK_VERSION + " was not found in the official catalog");
            return;
        }

        File archive = new File(context.getCacheDir(), "dxvk-" + DXVK_VERSION + ".wcp");
        try {
            Log.i(TAG, "Downloading DXVK " + DXVK_VERSION);
            if (!Downloader.downloadFile(remote.remoteUrl, archive)) {
                Log.e(TAG, "DXVK download failed");
                return;
            }

            AtomicReference<ContentProfile> extracted = new AtomicReference<>();
            AtomicReference<ContentsManager.InstallFailedReason> extractError = new AtomicReference<>();
            manager.extraContentFile(Uri.fromFile(archive), new ContentsManager.OnInstallFinishedCallback() {
                @Override
                public void onFailed(ContentsManager.InstallFailedReason reason, Exception error) {
                    extractError.set(reason);
                    if (error != null) Log.e(TAG, "DXVK archive validation failed", error);
                }

                @Override
                public void onSucceed(ContentProfile profile) {
                    extracted.set(profile);
                }
            });

            ContentProfile profile = extracted.get();
            if (profile == null || extractError.get() != null
                    || profile.type != ContentProfile.ContentType.CONTENT_TYPE_DXVK
                    || !DXVK_VERSION.equalsIgnoreCase(profile.verName)) {
                Log.e(TAG, "Downloaded DXVK package did not pass profile validation: " + extractError.get());
                return;
            }

            if (!manager.getUnTrustedContentFiles(profile).isEmpty()) {
                Log.e(TAG, "DXVK package contains targets outside the trusted DXVK file list; refusing automatic installation");
                ContentsManager.cleanTmpDir(context);
                return;
            }

            AtomicBoolean installed = new AtomicBoolean(false);
            AtomicReference<ContentsManager.InstallFailedReason> installError = new AtomicReference<>();
            manager.finishInstallContent(profile, new ContentsManager.OnInstallFinishedCallback() {
                @Override
                public void onFailed(ContentsManager.InstallFailedReason reason, Exception error) {
                    installError.set(reason);
                    if (error != null) Log.e(TAG, "DXVK installation failed", error);
                    if (reason == ContentsManager.InstallFailedReason.ERROR_EXIST) installed.set(true);
                }

                @Override
                public void onSucceed(ContentProfile installedProfile) {
                    installed.set(true);
                }
            });

            if (installed.get()) {
                manager.syncContents();
                Log.i(TAG, "DXVK " + DXVK_VERSION + " installed and registered");
            } else {
                Log.e(TAG, "DXVK installation did not complete: " + installError.get());
            }
        } finally {
            if (archive.exists()) archive.delete();
        }
    }

    private static boolean isDxvkInstalled(ContentsManager manager) {
        List<ContentProfile> installed = manager.getInstalledProfiles(ContentProfile.ContentType.CONTENT_TYPE_DXVK);
        for (ContentProfile profile : installed) {
            if (DXVK_VERSION.equalsIgnoreCase(profile.verName)) return true;
        }
        return false;
    }
}
