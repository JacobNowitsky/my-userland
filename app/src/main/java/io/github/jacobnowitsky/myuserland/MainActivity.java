package io.github.jacobnowitsky.myuserland;

import android.app.Activity;
import android.os.Bundle;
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

public class MainActivity extends Activity {
    private TextView output;
    private ScrollView scroll;
    private EditText input;
    private Button install, run;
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
        output = new TextView(this);
        output.setTextIsSelectable(true);
        output.setTypeface(android.graphics.Typeface.MONOSPACE);
        output.setPadding(24, 24, 24, 24);
        scroll = new ScrollView(this);
        scroll.addView(output);
        page.addView(install);
        page.addView(input);
        page.addView(run);
        page.addView(scroll);
        setContentView(page);

        install.setOnClickListener(v -> task(this::installUbuntu));
        run.setOnClickListener(v -> {
            String command = input.getText().toString().trim();
            if (command.isEmpty()) return;
            task(() -> {
                print("\n$ " + command + "\n");
                print("exit code " + ubuntu(command) + "\n");
            });
        });
        refresh(false);
        print("My Userland 0.4\n" + (ready.exists() ? "Ubuntu is installed.\n" : "Tap Install.\n"));
    }

    private interface Job { void run() throws Exception; }

    private void task(Job job) {
        refresh(true);
        new Thread(() -> {
            try {
                job.run();
            } catch (Exception e) {
                print("Error: " + e + "\n");
            }
            runOnUiThread(() -> refresh(false));
        }).start();
    }

    private void refresh(boolean busy) {
        install.setEnabled(!busy && !ready.exists());
        run.setEnabled(!busy && ready.exists());
        if (busy) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void print(String text) {
        runOnUiThread(() -> {
            output.append(text);
            // keep the screen log from growing without limit
            if (output.length() > 40000) {
                CharSequence all = output.getText();
                output.setText(all.subSequence(all.length() - 20000, all.length()));
            }
            scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
        });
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
        List<String> args = new ArrayList<>(Arrays.asList(
                libs + "/libproot.so", "--link2symlink", "--kill-on-exit", "-0",
                "-r", rootfs.getPath(), "-b", "/dev", "-b", "/proc", "-b", "/sys", "-w", "/root",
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
        process.getOutputStream().close(); // no keyboard input yet
        try (Reader reader = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)) {
            char[] buffer = new char[2048];
            for (int n; (n = reader.read(buffer)) > 0; ) print(new String(buffer, 0, n));
        }
        return process.waitFor();
    }
}
