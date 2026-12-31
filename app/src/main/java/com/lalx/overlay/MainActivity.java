package com.lalx.overlay;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int REQ_OVERLAY = 1001;
    private static final String PREFS = "lalx_hud_prefs";

    private CheckBox chkLock, chkCustom;
    private EditText edtCustomText;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        Button btnStart = findViewById(R.id.btnStart);
        Button btnStop = findViewById(R.id.btnStop);
        Button btnSaveCustom = findViewById(R.id.btnSaveCustom);
        chkLock = findViewById(R.id.chkLock);
        chkCustom = findViewById(R.id.chkCustom);
        edtCustomText = findViewById(R.id.edtCustomText);

        chkLock.setChecked(prefs.getBoolean("lock_touch", false));
        chkCustom.setChecked(prefs.getBoolean("custom_enabled", true));
        edtCustomText.setText(prefs.getString("custom_text", "LIVE • !mabar"));

        chkLock.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean("lock_touch", isChecked).apply();
            Intent i = new Intent(this, OverlayService.class);
            i.setAction(OverlayService.ACTION_REFRESH);
            startService(i);
        });

        chkCustom.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean("custom_enabled", isChecked).apply();
            Intent i = new Intent(this, OverlayService.class);
            i.setAction(OverlayService.ACTION_REFRESH);
            startService(i);
        });

        btnSaveCustom.setOnClickListener(v -> {
            String txt = edtCustomText.getText().toString().trim();
            prefs.edit()
                    .putString("custom_text", txt)
                    .putBoolean("custom_enabled", chkCustom.isChecked())
                    .apply();
            Intent i = new Intent(this, OverlayService.class);
            i.setAction(OverlayService.ACTION_REFRESH);
            startService(i);
            Toast.makeText(this, "Custom teks diperbarui", Toast.LENGTH_SHORT).show();
        });

        btnStart.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                Intent intent = new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())
                );
                startActivityForResult(intent, REQ_OVERLAY);
            } else {
                startOverlay();
            }
        });

        btnStop.setOnClickListener(v -> {
            stopService(new Intent(this, OverlayService.class));
            Toast.makeText(this, "Overlay dihentikan", Toast.LENGTH_SHORT).show();
        });
    }

    private void startOverlay() {
        Intent i = new Intent(this, OverlayService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        Toast.makeText(this, "Overlay aktif", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OVERLAY) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)) {
                startOverlay();
            } else {
                Toast.makeText(this, "Izin overlay ditolak", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
