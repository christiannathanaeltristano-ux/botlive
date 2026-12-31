package com.lalx.overlay;

import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class OverlayService extends Service {
    public static final String ACTION_REFRESH = "com.lalx.overlay.ACTION_REFRESH";
    private static final String PREFS = "lalx_hud_prefs";
    private static final String CHANNEL_ID = "lalx_overlay_ch";
    private static final String API_URL = "http://127.0.0.1:3000/api/status";

    private static final String[] BRAILLE = {"⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"};

    private WindowManager wm;
    private LinearLayout root;
    private WindowManager.LayoutParams params;
    private SharedPreferences prefs;

    // Zone 1: Mabar (Top-Left)
    private TextView tvMainLabel;
    private TextView tvQueueList;

    // Zone 2: Music (Top-Center)
    private TextView tvMusicTitle;
    private TextView tvMusicReq;

    // Zone 3: Custom (Top-Right)
    private TextView tvCustom;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int brailleIdx = 0;
    private boolean running = false;

    private String lastSong = "";
    private String lastReq = "";
    private String lastMain = "";
    private String lastQueue = "";

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            fetchStatus();
            handler.postDelayed(this, 1800);
        }
    };

    private final Runnable spinnerTask = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            if (!lastSong.isEmpty()) {
                brailleIdx = (brailleIdx + 1) % BRAILLE.length;
                tvMusicTitle.setText(BRAILLE[brailleIdx] + " " + lastSong);
            }
            handler.postDelayed(this, 120);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        running = true;

        startForegroundNotification();
        buildHud();
        applyPrefs();

        handler.post(pollTask);
        handler.post(spinnerTask);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_REFRESH.equals(intent.getAction())) {
            applyPrefs();
        }
        return START_STICKY;
    }

    private void startForegroundNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Lalx Overlay",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);

            Notification n = new Notification.Builder(this, CHANNEL_ID)
                    .setContentTitle("Lalx Pure HUD aktif")
                    .setContentText("Mabar • Musik • Custom Teks")
                    .setSmallIcon(android.R.drawable.ic_media_play)
                    .build();
            startForeground(1, n);
        }
    }

    private TextView makeHudText(float sp, boolean bold, int gravity) {
        TextView tv = new TextView(this);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTypeface(Typeface.create("sans-serif-condensed", bold ? Typeface.BOLD : Typeface.NORMAL));
        tv.setShadowLayer(4f, 0f, 1.5f, Color.BLACK);
        tv.setGravity(gravity);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        return tv;
    }

    private void buildHud() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int padH = dp(10);
        int padV = dp(6);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(padH, padV, padH, padV);
        root.setBackgroundColor(Color.TRANSPARENT);
        root.setWeightSum(10f);

        // ZONE 1: MABAR (Top-Left, 30%)
        LinearLayout zoneLeft = new LinearLayout(this);
        zoneLeft.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpLeft = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3.0f);
        lpLeft.rightMargin = dp(8);
        zoneLeft.setLayoutParams(lpLeft);

        tvMainLabel = makeHudText(12f, true, Gravity.START);
        tvMainLabel.setText("MAIN: -");

        tvQueueList = makeHudText(10.5f, false, Gravity.START);
        tvQueueList.setSingleLine(false);
        tvQueueList.setMaxLines(3);
        tvQueueList.setTextColor(Color.parseColor("#E6FFFFFF"));
        tvQueueList.setText("");

        zoneLeft.addView(tvMainLabel);
        zoneLeft.addView(tvQueueList);

        // ZONE 2: MUSIC (Top-Center, 42%)
        LinearLayout zoneCenter = new LinearLayout(this);
        zoneCenter.setOrientation(LinearLayout.VERTICAL);
        zoneCenter.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams lpCenter = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 4.2f);
        lpCenter.leftMargin = dp(4);
        lpCenter.rightMargin = dp(4);
        zoneCenter.setLayoutParams(lpCenter);

        tvMusicTitle = makeHudText(12f, true, Gravity.CENTER);
        tvMusicTitle.setText("");

        tvMusicReq = makeHudText(10f, false, Gravity.CENTER);
        tvMusicReq.setTextColor(Color.parseColor("#D8FFFFFF"));
        tvMusicReq.setText("");

        zoneCenter.addView(tvMusicTitle);
        zoneCenter.addView(tvMusicReq);

        // ZONE 3: CUSTOM TEXT (Top-Right, 28%)
        LinearLayout zoneRight = new LinearLayout(this);
        zoneRight.setOrientation(LinearLayout.VERTICAL);
        zoneRight.setGravity(Gravity.END);
        LinearLayout.LayoutParams lpRight = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2.8f);
        lpRight.leftMargin = dp(8);
        zoneRight.setLayoutParams(lpRight);

        tvCustom = makeHudText(11f, true, Gravity.END);
        tvCustom.setText("");

        zoneRight.addView(tvCustom);

        root.addView(zoneLeft);
        root.addView(zoneCenter);
        root.addView(zoneRight);

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;

        params = new WindowManager.LayoutParams(
                Math.max(dm.widthPixels, 1),
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.x = 0;
        params.y = dp(4);

        wm.addView(root, params);
    }

    private void applyPrefs() {
        if (root == null || params == null) return;
        boolean customOn = prefs.getBoolean("custom_enabled", true);
        String customText = prefs.getString("custom_text", "LIVE • !mabar");

        tvCustom.setVisibility(customOn && !customText.isEmpty() ? View.VISIBLE : View.INVISIBLE);
        tvCustom.setText(customText);

        // Pure HUD is always non-blocking for touch to game
        params.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try {
            wm.updateViewLayout(root, params);
        } catch (Exception ignored) {
        }
    }

    private void animateMusicIn(String title, String req) {
        tvMusicTitle.setText(BRAILLE[brailleIdx] + " " + title);
        tvMusicReq.setText(req.isEmpty() ? "" : "req by @" + req.replace("@", ""));

        tvMusicTitle.setAlpha(0f);
        tvMusicReq.setAlpha(0f);

        ValueAnimator trackAnim = ValueAnimator.ofFloat(0.28f, 0.02f);
        trackAnim.setDuration(520);
        trackAnim.addUpdateListener(anim -> {
            float ls = (float) anim.getAnimatedValue();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                tvMusicTitle.setLetterSpacing(ls);
            }
            tvMusicTitle.setAlpha(Math.min(1f, anim.getAnimatedFraction() * 1.4f));
        });
        trackAnim.start();

        tvMusicReq.setTranslationY(-dp(4));
        tvMusicReq.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(220)
                .setDuration(360)
                .start();
    }

    private void animateMainPromote(String mainName) {
        tvMainLabel.setText("MAIN: " + mainName);
        tvMainLabel.setAlpha(0f);
        tvMainLabel.setTranslationX(-dp(12));
        tvMainLabel.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(360)
                .start();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            ValueAnimator lsAnim = ValueAnimator.ofFloat(0.20f, 0.02f);
            lsAnim.setDuration(420);
            lsAnim.addUpdateListener(a -> tvMainLabel.setLetterSpacing((float) a.getAnimatedValue()));
            lsAnim.start();
        }
    }

    private void fetchStatus() {
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(API_URL);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(1200);
                conn.setReadTimeout(1200);
                conn.setRequestMethod("GET");

                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();

                JSONObject json = new JSONObject(sb.toString());

                // Music extraction
                String song = json.optString("title", "");
                if (song.isEmpty()) song = json.optString("song", "");
                String req = json.optString("requester", "");
                if (req.isEmpty()) req = json.optString("req", "");

                JSONObject musicObj = json.optJSONObject("music");
                if (musicObj != null) {
                    if (song.isEmpty()) song = musicObj.optString("title", musicObj.optString("song", ""));
                    if (req.isEmpty()) req = musicObj.optString("requester", musicObj.optString("user", ""));
                }

                // Mabar extraction
                String mainName = json.optString("main", "-");
                if (mainName.isEmpty()) mainName = "-";

                StringBuilder qBuilder = new StringBuilder();
                JSONArray vipArr = json.optJSONArray("vip");
                if (vipArr != null) {
                    for (int i = 0; i < Math.min(vipArr.length(), 2); i++) {
                        if (qBuilder.length() > 0) qBuilder.append("\n");
                        qBuilder.append("VIP ").append(vipArr.optString(i));
                    }
                }
                JSONArray regArr = json.optJSONArray("reg");
                if (regArr == null) regArr = json.optJSONArray("queue");
                if (regArr != null) {
                    int remaining = 3 - (qBuilder.length() == 0 ? 0 : qBuilder.toString().split("\n").length);
                    for (int i = 0; i < Math.min(regArr.length(), Math.max(0, remaining)); i++) {
                        if (qBuilder.length() > 0) qBuilder.append("\n");
                        qBuilder.append(i + 1).append(". ").append(regArr.optString(i));
                    }
                }

                final String fSong = song.trim();
                final String fReq = req.trim();
                final String fMain = mainName.trim();
                final String fQueue = qBuilder.toString();

                handler.post(() -> {
                    if (!running) return;

                    if (fSong.isEmpty()) {
                        if (!lastSong.isEmpty()) {
                            lastSong = "";
                            lastReq = "";
                            tvMusicTitle.setText("");
                            tvMusicReq.setText("");
                        }
                    } else if (!fSong.equals(lastSong) || !fReq.equals(lastReq)) {
                        lastSong = fSong;
                        lastReq = fReq;
                        animateMusicIn(fSong, fReq);
                    }

                    if (!fMain.equals(lastMain)) {
                        lastMain = fMain;
                        animateMainPromote(fMain);
                    }

                    if (!fQueue.equals(lastQueue)) {
                        lastQueue = fQueue;
                        tvQueueList.setText(fQueue);
                    }
                });
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (root != null && wm != null) {
            try {
                wm.removeView(root);
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
