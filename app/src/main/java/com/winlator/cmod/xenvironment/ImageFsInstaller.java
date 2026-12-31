package com.winlator.cmod.xenvironment;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;

import androidx.appcompat.app.AppCompatActivity;

import com.winlator.cmod.MainActivity;
import com.winlator.cmod.R;
import com.winlator.cmod.SettingsFragment;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.contents.OpenGLDriverManager;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.DownloadProgressDialog;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.core.ProtonPackageManager;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.WineInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public abstract class ImageFsInstaller {
    public static final byte LATEST_VERSION = 26;
    
    public abstract interface onInstallationFinish {
        public void call();
    }

    public interface InstallationProgressListener {
        void onProgress(int progress);
        void onFinished(boolean success);
    }

    private static void resetContainerImgVersions(Context context) {
        ContainerManager manager = new ContainerManager(context);
        for (Container container : manager.getContainers()) {
            container.putExtra("imgVersion", null);
            container.saveData();
        }
    }

    private static boolean installOpenGLFallback(Context context, ImageFs imageFs) {
        try {
            OpenGLDriverManager.ensureZinkFallback(context, imageFs.getLibDir());
            return true;
        } catch (Exception error) {
            return false;
        }
    }

    private static void installOptionalGoldberg(Context context) {
        Thread worker = new Thread(() -> {
            try {
                com.winlator.cmod.steam.SteamGoldberg.INSTANCE.ensureInstalled(context.getApplicationContext());
            } catch (Exception error) {
                android.util.Log.w("ImageFsInstaller", "Optional Goldberg installation failed", error);
            }
        }, "GoldbergComponentInstall");
        worker.start();
    }

    public static boolean installWineArchive(final Context context, String version, File archiveFile) {
        File rootDir = ImageFs.find(context).getRootDir();
        File outFile = new File(rootDir, "opt/" + version);
        FileUtils.delete(outFile);
        outFile.mkdirs();
        boolean success = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, archiveFile, outFile);
        if (!success) success = TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, archiveFile, outFile);
        if (!success) FileUtils.delete(outFile);
        return success;
    }

    public static void installWineFromAssets(final DownloadProgressDialog dialog, final AppCompatActivity activity) {
        String[] versions = activity.getResources().getStringArray(R.array.wine_entries);
        File rootDir = ImageFs.find(activity).getRootDir();
        final byte compressionRatio = 22;

        if (dialog != null) activity.runOnUiThread(() -> dialog.setMessage(R.string.installing_wine_files));

        for (String version : versions) {
            File outFile = new File(rootDir, "opt/" + version);
            outFile.mkdirs();
            final long contentLength = (long)(FileUtils.getSize(activity, version + ".tar.zst") * (100.0f / compressionRatio));
            AtomicLong totalSizeRef = new AtomicLong();

            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, activity, version + ".tar.zst", outFile, (file, size) -> {
                if (size > 0) {
                    long totalSize = totalSizeRef.addAndGet(size);
                    final int progress = (int)(((float)totalSize / contentLength) * 100);
                    if (dialog != null) activity.runOnUiThread(() -> dialog.setProgress(progress));
                }
                return file;
            });
         }
    }

    public static void installDriversFromAssets(final DownloadProgressDialog dialog, final AppCompatActivity activity) {
        
        if (dialog != null) activity.runOnUiThread(() -> dialog.setMessage(R.string.installing_drivers_files));
        AdrenotoolsManager adrenotoolsManager = new AdrenotoolsManager(activity);
        String[] adrenotoolsAssetDrivers = activity.getResources().getStringArray(R.array.wrapper_graphics_driver_version_entries);

        for (String driver : adrenotoolsAssetDrivers) {
            if (driver.equalsIgnoreCase("System") || !adrenotoolsManager.isFromResources(driver))
                continue;
            final byte compressionRatio = 22;
            final long contentLength = (long)(FileUtils.getSize(activity, adrenotoolsManager.getAssetPath(driver)) * (100.0f / compressionRatio));
            AtomicLong totalSizeRef = new AtomicLong();
            adrenotoolsManager.extractDriverFromResources(driver, (file, size) -> {
                if (size > 0) {
                    long totalSize = totalSizeRef.addAndGet(size);
                    final int progress = (int)(((float)totalSize / contentLength) * 100);
                    if (dialog != null) activity.runOnUiThread(() -> dialog.setProgress(progress));
                }
                return file;
            });
         }   
    }

    public static void installFromAssets(final MainActivity activity, onInstallationFinish callback) {
        AppUtils.keepScreenOn(activity);
        ImageFs imageFs = ImageFs.find(activity);
        File rootDir = imageFs.getRootDir();

        SettingsFragment.resetEmulatorsVersion(activity);

        final DownloadProgressDialog dialog = new DownloadProgressDialog(activity);
        dialog.show(R.string.installing_system_files);
        
        Executors.newSingleThreadExecutor().execute(() -> {
            clearRootDir(rootDir);
            final byte compressionRatio = 22;
            final long contentLength = (long)(FileUtils.getSize(activity, "imagefs.tar.zst") * (100.0f / compressionRatio));
            AtomicLong totalSizeRef = new AtomicLong();

            boolean success = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, activity, "imagefs.tar.zst", rootDir, (file, size) -> {
                if (size > 0) {
                    long totalSize = totalSizeRef.addAndGet(size);
                    final int progress = (int)(((float)totalSize / contentLength) * 100);
                    activity.runOnUiThread(() -> dialog.setProgress(progress));
                }
                return file;
            });

            if (success) success = installOpenGLFallback(activity, imageFs);
            if (success) {
                installWineFromAssets(dialog, activity);
                installDriversFromAssets(dialog, activity);
                installOptionalGoldberg(activity);
                imageFs.createImgVersionFile(LATEST_VERSION);
                FileUtils.symlink("libSDL2-2.0.so", new File(imageFs.getLibDir(), "libSDL2-2.0.so.0").getAbsolutePath());
                resetContainerImgVersions(activity);
            }
            else AppUtils.showToast(activity, R.string.unable_to_install_system_files);
            
            dialog.closeOnUiThread();
            activity.runOnUiThread(() -> {if (callback != null) callback.call();});
        });
    }

    // Download the large ImageFS archive on first launch instead of packaging it in the APK.
    // The three release parts are concatenated, size-checked and SHA-256 verified before extraction.
    public static void installFromRemoteSilently(final AppCompatActivity activity,
                                                   final InstallationProgressListener listener) {
        AppUtils.keepScreenOn(activity);
        Executors.newSingleThreadExecutor().execute(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            File archive = new File(activity.getCacheDir(), "imagefs.tar.zst");
            File partial = new File(activity.getCacheDir(), "imagefs.tar.zst.part");
            final long[] partSizes = {94371840L, 94371840L, 28807435L};
            final long totalSize = 217551115L;
            final String baseUrl = "https://github.com/stevenmx2/winlator-imagefs-v2/releases/download/imagefs-zstd22-opengl-928abd3/";
            final String expectedSha = "6d2ef38912d3818d8d6deb7ced2fcd69fcd6618012e526ee6b770f313e9c40b5";
            boolean downloaded = false;
            try {
                archive.delete();
                for (int attempt = 1; attempt <= 3 && !downloaded; attempt++) {
                    partial.delete();
                    try {
                        try (FileOutputStream output = new FileOutputStream(partial)) {
                            long copiedTotal = 0L;
                            for (int part = 0; part < partSizes.length; part++) {
                                HttpURLConnection connection = (HttpURLConnection)
                                        new URL(baseUrl + String.format(java.util.Locale.US, "imagefs.tar.zst.%02d", part)).openConnection();
                                connection.setConnectTimeout(30000);
                                connection.setReadTimeout(120000);
                                connection.setRequestProperty("User-Agent", "The-Evil-Within-2/0.6.0");
                                try {
                                    int code = connection.getResponseCode();
                                    if (code < 200 || code >= 300) throw new java.io.IOException("ImageFS HTTP " + code);
                                    long partCopied = 0L;
                                    try (InputStream input = connection.getInputStream()) {
                                        byte[] buffer = new byte[64 * 1024];
                                        int count;
                                        while ((count = input.read(buffer)) != -1) {
                                            partCopied += count;
                                            copiedTotal += count;
                                            if (partCopied > partSizes[part]) throw new java.io.IOException("ImageFS part exceeds expected size");
                                            output.write(buffer, 0, count);
                                            int progress = 5 + (int) (copiedTotal * 45L / totalSize);
                                            if (listener != null) activity.runOnUiThread(() -> listener.onProgress(progress));
                                        }
                                    }
                                    if (partCopied != partSizes[part]) throw new java.io.IOException("ImageFS part size mismatch");
                                } finally {
                                    connection.disconnect();
                                }
                            }
                            output.flush();
                        }
                        if (partial.length() != totalSize || !verifySha256(partial, expectedSha))
                            throw new java.io.IOException("ImageFS size/SHA-256 verification failed");
                        if (!partial.renameTo(archive)) throw new java.io.IOException("Unable to finalize ImageFS archive");
                        downloaded = true;
                    } catch (Exception attemptError) {
                        partial.delete();
                        android.util.Log.w("ImageFsInstaller", "ImageFS download attempt " + attempt + " failed", attemptError);
                        if (attempt == 3) throw attemptError;
                        Thread.sleep(2500L * attempt);
                    }
                }
                if (!downloaded) throw new java.io.IOException("Unable to download verified ImageFS after retries");

                ImageFs imageFs = ImageFs.find(activity);
                File rootDir = imageFs.getRootDir();
                SettingsFragment.resetEmulatorsVersion(activity);
                clearRootDir(rootDir);
                boolean success = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, activity,
                        Uri.fromFile(archive), rootDir, (file, size) -> file,
                        value -> {
                            if (listener != null) {
                                int progress = 50 + Math.max(0, Math.min(100, value)) * 28 / 100;
                                activity.runOnUiThread(() -> listener.onProgress(progress));
                            }
                        });
                if (success) success = installOpenGLFallback(activity, imageFs);
                if (success) {
                    // Proton 11 is downloaded and SHA-256 verified by DefaultComponentsInstaller.
                    if (listener != null) activity.runOnUiThread(() -> listener.onProgress(82));
                    installDriversFromAssets(null, activity);
                    installOptionalGoldberg(activity);
                    imageFs.createImgVersionFile(LATEST_VERSION);
                    FileUtils.symlink("libSDL2-2.0.so", new File(imageFs.getLibDir(), "libSDL2-2.0.so.0").getAbsolutePath());
                    resetContainerImgVersions(activity);
                }
                final boolean completed = success;
                activity.runOnUiThread(() -> {
                    if (listener != null) {
                        if (completed) listener.onProgress(100);
                        listener.onFinished(completed);
                    }
                });
            } catch (Exception error) {
                android.util.Log.e("ImageFsInstaller", "Remote ImageFS preparation failed", error);
                partial.delete();
                archive.delete();
                activity.runOnUiThread(() -> {
                    if (listener != null) listener.onFinished(false);
                });
            } finally {
                archive.delete();
                partial.delete();
            }
        });
    }

    private static boolean verifySha256(File file, String expected) {
        try (InputStream input = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) digest.update(buffer, 0, read);
            StringBuilder actual = new StringBuilder();
            for (byte value : digest.digest()) actual.append(String.format(java.util.Locale.US, "%02x", value & 0xff));
            return expected.equalsIgnoreCase(actual.toString());
        } catch (Exception error) {
            android.util.Log.e("ImageFsInstaller", "ImageFS SHA-256 verification failed", error);
            return false;
        }
    }

    public static void installFromAssetsSilently(final AppCompatActivity activity,
                                                   final InstallationProgressListener listener) {
        AppUtils.keepScreenOn(activity);
        ImageFs imageFs = ImageFs.find(activity);
        File rootDir = imageFs.getRootDir();
        SettingsFragment.resetEmulatorsVersion(activity);

        Executors.newSingleThreadExecutor().execute(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            clearRootDir(rootDir);
            final byte compressionRatio = 22;
            final long contentLength = (long)(FileUtils.getSize(activity, "imagefs.tar.zst") * (100.0f / compressionRatio));
            AtomicLong totalSizeRef = new AtomicLong();
            AtomicLong lastProgressDispatch = new AtomicLong(0L);
            AtomicInteger lastPublishedProgress = new AtomicInteger(-1);

            boolean success = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, activity,
                    "imagefs.tar.zst", rootDir, (file, size) -> {
                        if (size > 0 && contentLength > 0) {
                            long totalSize = totalSizeRef.addAndGet(size);
                            int progress = Math.min(75, (int)(((float)totalSize / contentLength) * 75));
                            long now = SystemClock.uptimeMillis();
                            int previous = lastPublishedProgress.get();
                            if (progress > previous
                                    && (progress >= 75 || progress - previous >= 2)
                                    && now - lastProgressDispatch.get() >= 120L) {
                                lastProgressDispatch.set(now);
                                lastPublishedProgress.set(progress);
                                if (listener != null) {
                                    activity.runOnUiThread(() -> listener.onProgress(progress));
                                }
                            }
                        }
                        return file;
                    });

            if (success) success = installOpenGLFallback(activity, imageFs);
            if (success) {
                installWineFromAssets(null, activity);
                if (listener != null) activity.runOnUiThread(() -> listener.onProgress(88));
                installDriversFromAssets(null, activity);
                installOptionalGoldberg(activity);
                if (listener != null) activity.runOnUiThread(() -> listener.onProgress(96));
                imageFs.createImgVersionFile(LATEST_VERSION);
                FileUtils.symlink("libSDL2-2.0.so",
                        new File(imageFs.getLibDir(), "libSDL2-2.0.so.0").getAbsolutePath());
                resetContainerImgVersions(activity);
            } else {
                AppUtils.showToast(activity, R.string.unable_to_install_system_files);
            }

            final boolean completed = success;
            activity.runOnUiThread(() -> {
                if (listener != null && completed) listener.onProgress(100);
                if (listener != null) listener.onFinished(completed);
            });
        });
    }

    public static boolean installIfNeeded(final MainActivity activity, onInstallationFinish callback) {
        ImageFs imageFs = ImageFs.find(activity);
        
        if (!imageFs.isValid() || imageFs.getVersion() < LATEST_VERSION) {
            installFromAssets(activity, callback);
            return true;
        }    
        
        return false;
    }

    private static void clearOptDir(File optDir) {
        File[] files = optDir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.getName().equals("installed-wine")) continue;
                if (ProtonPackageManager.isKnownPackage(file.getName())
                        && !WineInfo.MAIN_WINE_VERSION.identifier().equals(file.getName())) continue;
                FileUtils.delete(file);
            }
        }
    }

    private static void clearRootDir(File rootDir) {
        if (rootDir.isDirectory()) {
            File[] files = rootDir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isDirectory()) {
                        String name = file.getName();
                        if (name.equals("home")) {
                            continue;
                        }
                        if (name.equals("opt") && !FileUtils.isSymlink(file)) {
                            clearOptDir(file);
                            continue;
                        }
                    }
                    FileUtils.delete(file);
                }
            }
        }
        else rootDir.mkdirs();
    }
}