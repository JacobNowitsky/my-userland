package io.github.jacobnowitsky.myuserland;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView view = new TextView(this);
        view.setPadding(48, 96, 48, 48);
        view.setTextSize(18);
        view.setText("My Userland 0.1\n\nDevice: " + Build.MANUFACTURER + " " + Build.MODEL
                + "\nAndroid: " + Build.VERSION.RELEASE
                + "\nCPU: " + Build.SUPPORTED_ABIS[0]);
        setContentView(view);
    }
}
