package io.github.jacobnowitsky.myuserland;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class MainActivity extends Activity {
    // Shared by every copy of the screen, so commands and their output survive a redraw
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final StringBuilder log = new StringBuilder();
    private static final Set<Process> processes = ConcurrentHashMap.newKeySet();
    private static MainActivity screen;
    private static int busy;
    private static boolean installing;

    private TextView output;
    private ScrollView scroll;
    private EditText input;
    private Button install, run, stop;
    private File rootfs, ready;
    private String libs;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        libs = getApplicationInfo().nativeLibraryDir;
        rootfs = new File(getFilesDir(), "ubuntu");
        ready = new File(getFilesDir(), "ubuntu.ready");

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        install = new Button(this);
        install.setText("Install Ubuntu 22.04");
        input = new EditText(this);
        input.setHint("command, for example: apt update");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);
        run = new Button(this);
        run.setText("Run");
        stop = new Button(this);
        stop.setText("Stop all commands");
        output = new TextView(this);
        output.setTextIsSelectable(true);
        output.setTypeface(android.graphics.Typeface.MONOSPACE);
        output.setPadding(24, 24, 24, 24);
        scroll = new ScrollView(this);
        scroll.addView(output);
        page.addView(install);
        page.addView(input);
        page.addView(run);
        page.addView(stop);
        page.addView(scroll);
        setContentView(page);

        install.setOnClickListener(v -> {
            installing = true;
            task(() -> {
                try {
                    installUbuntu();
                } finally {
                    main.post(() -> installing = false);
                }
            });
        });
        stop.setOnClickListener(v -> {
            for (Process process : processes) process.destroy();
        });
        run.setOnClickListener(v -> {
            String command = input.getText().toString().trim();
            if (command.isEmpty()) return;
            task(() -> {
                print("\n$ " + command + "\n");
                print("exit code " + ubuntu(command) + "\n");
            });
        });
        screen = this;
        String storage = android.Manifest.permission.WRITE_EXTERNAL_STORAGE;
        if (checkSelfPermission(storage) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {storage}, 1);
        }
        Backup.start(new File(rootfs, "root"));
        if (log.length() == 0) {
            print("My Userland 0.8\n" + (ready.exists() ? "Ubuntu is installed.\n" : "Tap Install.\n"));
        }
        show();
        refresh();
    }

    @Override
    protected void onDestroy() {
        if (screen == this) screen = null;
        super.onDestroy();
    }

    private interface Job { void run() throws Exception; }

    // Called on the screen thread. The service keeps the app alive until every job ends.
    private void task(Job job) {
        busy++;
        startService(new Intent(this, KeepAliveService.class));
        refresh();
        new Thread(() -> {
            try {
                job.run();
            } catch (Exception e) {
                print("Error: " + e + "\n");
            }
            main.post(() -> {
                if (--busy == 0) {
                    getApplicationContext().stopService(
                            new Intent(getApplicationContext(), KeepAliveService.class));
                }
                if (screen != null) screen.refresh();
            });
        }).start();
    }

    private void refresh() {
        install.setEnabled(!installing && !ready.exists());
        run.setEnabled(ready.exists());
        stop.setEnabled(busy > 0);
        if (busy > 0) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    static void print(String text) {
        main.post(() -> {
            log.append(text);
            // keep the screen log from growing without limit
            if (log.length() > 40000) log.delete(0, log.length() - 20000);
            if (screen != null) screen.show();
        });
    }

    private void show() {
        output.setText(log);
        scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private void installUbuntu() throws Exception {
        File archive = new File(getCacheDir(), "ubuntu-base.tar.gz");
        print("Downloading Ubuntu...\n");
        download(BuildConfig.UBUNTU_URL, archive, BuildConfig.UBUNTU_SHA256);

        print("Unpacking...\n");
        exec(Arrays.asList("/system/bin/rm", "-rf", rootfs.getPath()));
        if (!rootfs.mkdirs()) throw new IOException("cannot create " + rootfs);
        int code = exec(Arrays.asList(libs + "/libproot.so", "--link2symlink",
                "/system/bin/tar", "-xzf", archive.getPath(), "-C", rootfs.getPath(),
                "--exclude=dev"));
        if (code != 0) throw new IOException("unpacking failed, exit code " + code);

        new File(rootfs, "dev").mkdirs();
        write(new File(rootfs, "etc/resolv.conf"), "nameserver 1.1.1.1\nnameserver 8.8.8.8\n");
        write(new File(rootfs, "etc/apt/apt.conf.d/99proot"), "APT::Sandbox::User \"root\";\n");
        archive.delete();
        if (ubuntu("grep PRETTY_NAME /etc/os-release") != 0) {
            throw new IOException("Ubuntu did not start");
        }
        if (!ready.createNewFile()) throw new IOException("cannot save install state");
        print("Ubuntu is installed.\n");
    }

    private void download(String address, File target, String sha256) throws Exception {
        // Keep what has arrived and continue from there when the connection drops.
        for (int attempt = 1; ; attempt++) {
            try {
                fetch(address, target);
                break;
            } catch (IOException e) {
                long got = target.length() / 1024;
                if (attempt == 20) throw new IOException("gave up with " + got + " KB: " + e);
                print("Connection lost at " + got + " KB, retrying (" + attempt + ")...\n");
                Thread.sleep(3000);
            }
        }
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(target)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0; ) digest.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format("%02x", b & 0xff));
        if (!hex.toString().equals(sha256)) {
            target.delete();
            throw new IOException("download is damaged, tap Install again");
        }
    }

    private void fetch(String address, File target) throws IOException {
        long have = target.length();
        HttpURLConnection link = (HttpURLConnection) new URL(address).openConnection();
        link.setConnectTimeout(30000);
        link.setReadTimeout(60000);
        link.setRequestProperty("Accept-Encoding", "identity");
        if (have > 0) link.setRequestProperty("Range", "bytes=" + have + "-");
        try {
            int status = link.getResponseCode();
            if (status == 416) return; // nothing left to fetch, the checksum decides
            if (status != 200 && status != 206) throw new IOException("server said " + status);
            boolean resume = status == 206;
            long expected = link.getContentLengthLong();
            if (expected >= 0 && resume) expected += have;
            long total = resume ? have : 0;
            long shown = total;
            try (InputStream in = link.getInputStream();
                 OutputStream out = new FileOutputStream(target, resume)) {
                byte[] buffer = new byte[65536];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                    total += n;
                    if (total - shown >= 2 * 1024 * 1024) {
                        shown = total;
                        print(total / 1024 / 1024 + " MB\n");
                    }
                }
            }
            if (expected >= 0 && total < expected) throw new IOException("download ended early");
        } finally {
            link.disconnect();
        }
    }

    private void write(File file, String text) throws IOException {
        file.delete(); // it may be a link pointing elsewhere
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private int ubuntu(String command) throws Exception {
        // Android has no /dev/shm, so a folder inside Ubuntu stands in for it
        File shm = new File(rootfs, "tmp/shm");
        shm.mkdirs();
        List<String> args = new ArrayList<>(Arrays.asList(
                libs + "/libproot.so", "--link2symlink", "--sysvipc", "--kill-on-exit", "-0",
                "-r", rootfs.getPath(), "-b", "/dev", "-b", shm.getPath() + ":/dev/shm",
                "-b", "/proc", "-b", "/sys", "-w", "/root"));
        // Some phones hide /proc/stat, which makes tools think /proc is missing
        if (!new File("/proc/stat").canRead()) {
            File stat = new File(getFilesDir(), "proc.stat");
            write(stat, "cpu  1 0 1 1 0 0 0 0 0 0\ncpu0 1 0 1 1 0 0 0 0 0 0\nbtime 0\n");
            args.add("-b");
            args.add(stat.getPath() + ":/proc/stat");
        }
        args.addAll(Arrays.asList(
                "/usr/bin/env", "-i", "HOME=/root", "LANG=C.UTF-8",
                "DEBIAN_FRONTEND=noninteractive",
                "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                "/bin/bash", "-c", command));
        return exec(args);
    }

    private int exec(List<String> args) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(args);
        builder.redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        env.put("LD_LIBRARY_PATH", libs);
        env.put("PROOT_LOADER", libs + "/libproot-loader.so");
        env.put("PROOT_TMP_DIR", getCacheDir().getPath());
        Process process = builder.start();
        processes.add(process);
        process.getOutputStream().close(); // no keyboard input yet
        try (Reader reader = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)) {
            char[] buffer = new char[2048];
            for (int n; (n = reader.read(buffer)) > 0; ) print(new String(buffer, 0, n));
        } finally {
            processes.remove(process);
        }
        return process.waitFor();
    }
}
