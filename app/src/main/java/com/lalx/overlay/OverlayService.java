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
import android.view.MotionEvent;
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
    private SharedPreferences prefs;

    private LinearLayout boxMabar, boxMusic, boxCustom;
    private WindowManager.LayoutParams lpMabar, lpMusic, lpCustom;

    private TextView tvMainLabel, tvQueueList;
    private TextView tvMusicTitle, tvMusicReq;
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
        buildWidgets();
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

    private WindowManager.LayoutParams makeParams(int x, int y, boolean locked) {
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (locked) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        return lp;
    }

    private void attachDrag(View view, WindowManager.LayoutParams lp, String keyX, String keyY) {
        view.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (prefs.getBoolean("lock_touch", false)) return false;
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = lp.x;
                        startY = lp.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lp.x = startX + Math.round(event.getRawX() - touchX);
                        lp.y = startY + Math.round(event.getRawY() - touchY);
                        try {
                            wm.updateViewLayout(v, lp);
                        } catch (Exception ignored) {
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        prefs.edit()
                                .putInt(keyX, lp.x)
                                .putInt(keyY, lp.y)
                                .apply();
                        return true;
                }
                return false;
            }
        });
    }

    private void buildWidgets() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenW = Math.max(dm.widthPixels, 1080);
        boolean locked = prefs.getBoolean("lock_touch", false);

        // 1. MABAR (Default Top-Left)
        boxMabar = new LinearLayout(this);
        boxMabar.setOrientation(LinearLayout.VERTICAL);
        boxMabar.setPadding(dp(8), dp(4), dp(8), dp(4));

        tvMainLabel = makeHudText(12f, true, Gravity.START);
        tvMainLabel.setMaxWidth(dp(180));
        tvMainLabel.setText("MAIN: -");

        tvQueueList = makeHudText(10.5f, false, Gravity.START);
        tvQueueList.setSingleLine(false);
        tvQueueList.setMaxLines(3);
        tvQueueList.setMaxWidth(dp(180));
        tvQueueList.setTextColor(Color.parseColor("#E6FFFFFF"));
        tvQueueList.setText("");

        boxMabar.addView(tvMainLabel);
        boxMabar.addView(tvQueueList);

        int mX = prefs.getInt("mabar_x", dp(16));
        int mY = prefs.getInt("mabar_y", dp(40));
        lpMabar = makeParams(mX, mY, locked);
        attachDrag(boxMabar, lpMabar, "mabar_x", "mabar_y");
        wm.addView(boxMabar, lpMabar);

        // 2. MUSIC (Default Top-Center)
        boxMusic = new LinearLayout(this);
        boxMusic.setOrientation(LinearLayout.VERTICAL);
        boxMusic.setGravity(Gravity.CENTER_HORIZONTAL);
        boxMusic.setPadding(dp(10), dp(4), dp(10), dp(4));

        tvMusicTitle = makeHudText(12f, true, Gravity.CENTER);
        tvMusicTitle.setMaxWidth(dp(240));

        tvMusicReq = makeHudText(10f, false, Gravity.CENTER);
        tvMusicReq.setMaxWidth(dp(240));
        tvMusicReq.setTextColor(Color.parseColor("#D8FFFFFF"));

        boxMusic.addView(tvMusicTitle);
        boxMusic.addView(tvMusicReq);

        int muX = prefs.getInt("music_x", Math.max(dp(120), (screenW / 2) - dp(90)));
        int muY = prefs.getInt("music_y", dp(48));
        lpMusic = makeParams(muX, muY, locked);
        attachDrag(boxMusic, lpMusic, "music_x", "music_y");
        wm.addView(boxMusic, lpMusic);

        // 3. CUSTOM TEXT (Default Top-Right)
        boxCustom = new LinearLayout(this);
        boxCustom.setOrientation(LinearLayout.VERTICAL);
        boxCustom.setGravity(Gravity.END);
        boxCustom.setPadding(dp(8), dp(4), dp(8), dp(4));

        tvCustom = makeHudText(11f, true, Gravity.END);
        tvCustom.setMaxWidth(dp(180));
        boxCustom.addView(tvCustom);

        int cX = prefs.getInt("custom_x", Math.max(dp(200), screenW - dp(160)));
        int cY = prefs.getInt("custom_y", dp(40));
        lpCustom = makeParams(cX, cY, locked);
        attachDrag(boxCustom, lpCustom, "custom_x", "custom_y");
        wm.addView(boxCustom, lpCustom);
    }

    private void updateLockFlag(View v, WindowManager.LayoutParams lp, boolean locked) {
        if (locked) {
            lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            v.setBackgroundColor(Color.TRANSPARENT);
        } else {
            lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            v.setBackgroundColor(Color.parseColor("#44000000"));
        }
        try {
            wm.updateViewLayout(v, lp);
        } catch (Exception ignored) {
        }
    }

    private void applyPrefs() {
        if (boxMabar == null || boxMusic == null || boxCustom == null) return;

        boolean locked = prefs.getBoolean("lock_touch", false);
        boolean customOn = prefs.getBoolean("custom_enabled", true);
        String customText = prefs.getString("custom_text", "LIVE • !mabar");

        tvCustom.setText(customText);
        boxCustom.setVisibility(customOn && !customText.isEmpty() ? View.VISIBLE : View.GONE);

        // Placeholder saat unlock agar posisi Musik tetap terlihat & mudah digeser
        if (lastSong.isEmpty()) {
            if (!locked) {
                tvMusicTitle.setText("⠋ [Area Musik]");
                tvMusicReq.setText("req by @user");
                boxMusic.setVisibility(View.VISIBLE);
            } else {
                tvMusicTitle.setText("");
                tvMusicReq.setText("");
                boxMusic.setVisibility(View.GONE);
            }
        } else {
            boxMusic.setVisibility(View.VISIBLE);
        }

        updateLockFlag(boxMabar, lpMabar, locked);
        updateLockFlag(boxMusic, lpMusic, locked);
        updateLockFlag(boxCustom, lpCustom, locked);
    }

    private void animateMusicIn(String title, String req) {
        boxMusic.setVisibility(View.VISIBLE);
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

                String song = json.optString("title", "");
                if (song.isEmpty()) song = json.optString("song", "");
                String req = json.optString("requester", "");
                if (req.isEmpty()) req = json.optString("req", "");

                JSONObject musicObj = json.optJSONObject("music");
                if (musicObj != null) {
                    if (song.isEmpty()) song = musicObj.optString("title", musicObj.optString("song", ""));
                    if (req.isEmpty()) req = musicObj.optString("requester", musicObj.optString("user", ""));
                }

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
                    boolean locked = prefs.getBoolean("lock_touch", false);

                    if (fSong.isEmpty()) {
                        if (!lastSong.isEmpty()) {
                            lastSong = "";
                            lastReq = "";
                            if (locked) {
                                tvMusicTitle.setText("");
                                tvMusicReq.setText("");
                                boxMusic.setVisibility(View.GONE);
                            } else {
                                tvMusicTitle.setText("⠋ [Area Musik]");
                                tvMusicReq.setText("req by @user");
                                boxMusic.setVisibility(View.VISIBLE);
                            }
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
        if (wm != null) {
            try { if (boxMabar != null) wm.removeView(boxMabar); } catch (Exception ignored) {}
            try { if (boxMusic != null) wm.removeView(boxMusic); } catch (Exception ignored) {}
            try { if (boxCustom != null) wm.removeView(boxCustom); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
