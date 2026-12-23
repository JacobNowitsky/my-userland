package io.github.jacobnowitsky.myuserland;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView view = new TextView(this);
        view.setPadding(48, 96, 48, 48);
        view.setTextSize(18);
        view.setText("My Userland 0.2\n\nDevice: " + Build.MANUFACTURER + " " + Build.MODEL
                + "\nAndroid: " + Build.VERSION.RELEASE
                + "\nCPU: " + Build.SUPPORTED_ABIS[0]
                + "\n\nLinux engine:\n" + engineVersion());
        setContentView(view);
    }

    private String engineVersion() {
        String libs = getApplicationInfo().nativeLibraryDir;
        try {
            ProcessBuilder builder = new ProcessBuilder(libs + "/libproot.so", "--version");
            builder.redirectErrorStream(true);
            builder.environment().put("LD_LIBRARY_PATH", libs);
            builder.environment().put("PROOT_LOADER", libs + "/libproot-loader.so");
            Process process = builder.start();
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) output.append(line).append('\n');
            }
            return output + "exit code " + process.waitFor();
        } catch (IOException | InterruptedException e) {
            return "failed: " + e.getMessage();
        }
    }
}
