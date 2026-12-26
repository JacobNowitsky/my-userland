package io.github.jacobnowitsky.myuserland;

import android.os.Environment;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Copies files saved in Ubuntu's /root to Downloads/MyUserland on the phone.
 * "latest" holds the newest copy, "history" keeps the last copy of each day.
 * Nothing is ever deleted from the phone. Hidden files and folders are skipped.
 */
final class Backup {
    private static final long LIMIT = 20 * 1024 * 1024;
    private static ScheduledExecutorService timer;
    private static String lastError = "";

    static synchronized void start(File home) {
        if (timer != null) return;
        timer = Executors.newSingleThreadScheduledExecutor();
        timer.scheduleWithFixedDelay(() -> run(home), 2, 5, TimeUnit.SECONDS);
    }

    private static void run(File home) {
        try {
            File target = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "MyUserland");
            walk(home, "", target, 0);
            lastError = "";
        } catch (Exception e) {
            // report a problem once, not every few seconds
            if (!e.toString().equals(lastError)) {
                lastError = e.toString();
                MainActivity.print("Backup failed: " + lastError + "\n");
            }
        }
    }

    private static void walk(File folder, String path, File target, int depth) throws IOException {
        File[] files = folder.listFiles();
        if (files == null || depth > 8) return;
        for (File file : files) {
            String name = path + file.getName();
            if (file.getName().startsWith(".") || Files.isSymbolicLink(file.toPath())) continue;
            if (file.isDirectory()) {
                // empty folders are copied too
                File mirror = new File(target, "latest/" + name);
                if (!mirror.isDirectory() && !mirror.mkdirs()) {
                    throw new IOException("cannot create " + mirror + ", is storage allowed?");
                }
                walk(file, name + "/", target, depth + 1);
            } else if (file.isFile() && file.length() <= LIMIT) {
                File latest = new File(target, "latest/" + name);
                if (latest.exists() && latest.length() == file.length()
                        && latest.lastModified() >= file.lastModified()) continue;
                String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
                copy(file, new File(target, "history/" + day + "/" + name));
                copy(file, latest); // last, so a failed copy is tried again
                MainActivity.print("Copied to phone: " + name + "\n");
            }
        }
    }

    private static void copy(File from, File to) throws IOException {
        File folder = to.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("cannot create " + folder + ", is storage allowed?");
        }
        Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
}
