package com.lalx.overlay;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {
    private EditText etUrl;
    private CheckBox cbLocked;
    private SeekBar sbAlpha;
    private TextView tvAlpha;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences("lalx_overlay", MODE_PRIVATE);
        etUrl = findViewById(R.id.etUrl);
        cbLocked = findViewById(R.id.cbLocked);
        sbAlpha = findViewById(R.id.sbAlpha);
        tvAlpha = findViewById(R.id.tvAlpha);
        Button btnStart = findViewById(R.id.btnStart);
        Button btnStop = findViewById(R.id.btnStop);

        etUrl.setText(prefs.getString("url", "http://127.0.0.1:3000/api/status"));
        cbLocked.setChecked(prefs.getBoolean("locked", false));
        int alpha = prefs.getInt("alpha", 85);
        sbAlpha.setProgress(alpha);
        tvAlpha.setText("Transparansi kartu: " + alpha + "%");

        sbAlpha.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int v = Math.max(25, progress);
                tvAlpha.setText("Transparansi kartu: " + v + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        btnStart.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
                Toast.makeText(this, "Aktifkan izin tampil di atas aplikasi lain", Toast.LENGTH_LONG).show();
                return;
            }
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 101);
            }
            String url = etUrl.getText().toString().trim();
            int a = Math.max(25, sbAlpha.getProgress());
            boolean locked = cbLocked.isChecked();
            prefs.edit()
                    .putString("url", url)
                    .putInt("alpha", a)
                    .putBoolean("locked", locked)
                    .apply();

            Intent svc = new Intent(this, OverlayService.class);
            svc.putExtra("url", url);
            svc.putExtra("alpha", a);
            svc.putExtra("locked", locked);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc);
            } else {
                startService(svc);
            }
            Toast.makeText(this, "Overlay aktif", Toast.LENGTH_SHORT).show();
        });

        btnStop.setOnClickListener(v -> {
            Intent svc = new Intent(this, OverlayService.class);
            stopService(svc);
            Toast.makeText(this, "Overlay dimatikan", Toast.LENGTH_SHORT).show();
        });
    }
}
