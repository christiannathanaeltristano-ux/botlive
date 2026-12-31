package com.lalx.overlay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OverlayService extends Service {
    private static final String CHANNEL_ID = "lalx_overlay_ch";
    private static final String ACTION_TOGGLE_LOCK = "com.lalx.overlay.TOGGLE_LOCK";
    private static final String ACTION_STOP = "com.lalx.overlay.STOP";

    private WindowManager wm;
    private View overlayView;
    private WindowManager.LayoutParams params;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private String endpoint = "http://127.0.0.1:3000/api/status";
    private boolean locked = false;
    private int alphaPct = 85;
    private boolean running = false;

    private TextView tvCoin, tvMusicTitle, tvMusicReq, tvMusicQueue, tvMabarNow, tvVipList, tvRegList;

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            fetchStatus();
            handler.postDelayed(this, 1500);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        startForeground(1, buildNotification());
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        setupOverlay();
        running = true;
        handler.post(pollTask);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_STOP.equals(action)) {
                stopSelf();
                return START_NOT_STICKY;
            }
            if (ACTION_TOGGLE_LOCK.equals(action)) {
                locked = !locked;
                applyLockState();
                updateNotification();
                return START_STICKY;
            }
            if (intent.hasExtra("url")) {
                endpoint = intent.getStringExtra("url");
            }
            if (intent.hasExtra("alpha")) {
                alphaPct = intent.getIntExtra("alpha", 85);
                if (overlayView != null) overlayView.setAlpha(alphaPct / 100f);
            }
            if (intent.hasExtra("locked")) {
                locked = intent.getBooleanExtra("locked", false);
                applyLockState();
                updateNotification();
            }
        }
        return START_STICKY;
    }

    private void setupOverlay() {
        overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_card, null);
        tvCoin = overlayView.findViewById(R.id.tvCoin);
        tvMusicTitle = overlayView.findViewById(R.id.tvMusicTitle);
        tvMusicReq = overlayView.findViewById(R.id.tvMusicReq);
        tvMusicQueue = overlayView.findViewById(R.id.tvMusicQueue);
        tvMabarNow = overlayView.findViewById(R.id.tvMabarNow);
        tvVipList = overlayView.findViewById(R.id.tvVipList);
        tvRegList = overlayView.findViewById(R.id.tvRegList);

        overlayView.setAlpha(alphaPct / 100f);

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (locked) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 18;
        params.y = 90;

        overlayView.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (locked) return false;
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = params.x;
                        startY = params.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = startX + (int) (event.getRawX() - touchX);
                        params.y = startY + (int) (event.getRawY() - touchY);
                        wm.updateViewLayout(overlayView, params);
                        return true;
                }
                return false;
            }
        });

        wm.addView(overlayView, params);
    }

    private void applyLockState() {
        if (overlayView == null || params == null) return;
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (locked) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        params.flags = flags;
        wm.updateViewLayout(overlayView, params);
    }

    private void fetchStatus() {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(endpoint);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(1200);
                conn.setReadTimeout(1200);
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONObject json = new JSONObject(sb.toString());
                handler.post(() -> render(json));
            } catch (Exception e) {
                handler.post(() -> tvMusicTitle.setText("Menunggu bot..."));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private void render(JSONObject d) {
        int totalCoins = d.optInt("totalCoins", 0);
        tvCoin.setText(totalCoins + " koin");

        JSONObject music = d.optJSONObject("music");
        if (music != null) {
            JSONObject cur = music.optJSONObject("current");
            if (cur != null) {
                tvMusicTitle.setText(cur.optString("title", cur.optString("query", "-")));
                tvMusicReq.setText("req: " + cur.optString("requester", "-"));
            } else {
                tvMusicTitle.setText("Lagu: kosong");
                tvMusicReq.setText("ketik !play <judul>");
            }
            JSONArray mq = music.optJSONArray("queue");
            if (mq != null && mq.length() > 0) {
                StringBuilder qb = new StringBuilder("Next (" + mq.length() + "):\n");
                int max = Math.min(2, mq.length());
                for (int i = 0; i < max; i++) {
                    JSONObject it = mq.optJSONObject(i);
                    if (it == null) continue;
                    qb.append(i + 1).append(". ")
                      .append(it.optString("query", "-"))
                      .append(" (").append(it.optString("requester", "-")).append(")");
                    if (i < max - 1) qb.append("\n");
                }
                tvMusicQueue.setText(qb.toString());
            } else {
                tvMusicQueue.setText("Next: -");
            }
        }

        JSONObject now = d.optJSONObject("now");
        if (now != null) {
            tvMabarNow.setText("MAIN: " + now.optString("nickname", "-") + " (" + now.optString("nickGame", "-") + ")");
        } else {
            tvMabarNow.setText("MAIN: -");
        }

        JSONArray vip = d.optJSONArray("vip");
        if (vip != null && vip.length() > 0) {
            StringBuilder vb = new StringBuilder("VIP (" + vip.length() + "):\n");
            int max = Math.min(3, vip.length());
            for (int i = 0; i < max; i++) {
                JSONObject it = vip.optJSONObject(i);
                if (it == null) continue;
                vb.append(i + 1).append(". ")
                  .append(it.optString("nickname", "-"))
                  .append(" -> ").append(it.optString("nickGame", "-"));
                if (i < max - 1) vb.append("\n");
            }
            tvVipList.setText(vb.toString());
        } else {
            tvVipList.setText("VIP (0): -");
        }

        JSONArray reg = d.optJSONArray("regular");
        if (reg != null && reg.length() > 0) {
            StringBuilder rb = new StringBuilder("REG (" + reg.length() + "):\n");
            int max = Math.min(4, reg.length());
            for (int i = 0; i < max; i++) {
                JSONObject it = reg.optJSONObject(i);
                if (it == null) continue;
                rb.append(i + 1).append(". ")
                  .append(it.optString("nickname", "-"))
                  .append(" -> ").append(it.optString("nickGame", "-"));
                if (i < max - 1) rb.append("\n");
            }
            tvRegList.setText(rb.toString());
        } else {
            tvRegList.setText("REG (0): -");
        }
    }

    private Notification buildNotification() {
        Intent lockIntent = new Intent(this, OverlayService.class).setAction(ACTION_TOGGLE_LOCK);
        PendingIntent lockPi = PendingIntent.getService(this, 1, lockIntent, PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, OverlayService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 2, stopIntent, PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        return b.setContentTitle("Lalx Live Overlay")
                .setContentText(locked ? "Status: Terkunci (tembus sentuhan)" : "Status: Bisa digeser")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .addAction(0, locked ? "Unlock" : "Lock", lockPi)
                .addAction(0, "Stop", stopPi)
                .setOngoing(true)
                .build();
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(1, buildNotification());
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Lalx Overlay", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        if (overlayView != null && wm != null) {
            try { wm.removeView(overlayView); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
