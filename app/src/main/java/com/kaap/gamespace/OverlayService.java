package com.kaap.gamespace;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Floating bubble + panel. Watches the foreground app and restores clocks when the game is left. */
public class OverlayService extends Service {
    static volatile boolean running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private ScheduledExecutorService worker;
    private WindowManager wm;
    private WindowManager.LayoutParams params;
    private LinearLayout root, panel;
    private TextView stats;
    private volatile String game;
    private volatile int mode;
    private int away;
    private boolean seen;
    private long started;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        game = intent.getStringExtra("pkg");
        mode = intent.getIntExtra("mode", 1);
        away = 0;
        seen = false;
        started = System.currentTimeMillis();

        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("gs", "Game Space", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "gs")
                .setSmallIcon(R.drawable.ic_launcher).setContentTitle("Game Space aktif").build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }

        if (root != null) wm.removeView(root);
        show();
        if (worker == null) {
            worker = Executors.newSingleThreadScheduledExecutor();
            worker.scheduleWithFixedDelay(this::tick, 1, 2, TimeUnit.SECONDS);
        }
        running = true;
        return START_NOT_STICKY;
    }

    private void show() {
        wm = getSystemService(WindowManager.class);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        TextView bubble = Ui.button(this, "GS", 0xCC0E1116, Tuner.COLORS[mode]);
        root.addView(bubble, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.box(this, 0xEE0E1116));
        int pad = Ui.dp(this, 12);
        panel.setPadding(pad, pad, pad, pad);
        panel.setVisibility(View.GONE);

        stats = Ui.text(this, "...", 13, Ui.TEXT);
        panel.addView(stats);
        panel.addView(Ui.segments(this, Tuner.NAMES, mode, Tuner.COLORS, i -> {
            mode = i;
            bubble.setTextColor(Tuner.COLORS[i]);
            worker.execute(() -> Tuner.apply(this, i));
        }), Ui.row(this));
        TextView clean = Ui.button(this, "Bersihkan RAM", Ui.CARD, Ui.TEXT);
        clean.setOnClickListener(v -> worker.execute(() -> Root.run("am kill-all")));
        panel.addView(clean, Ui.row(this));
        TextView stop = Ui.button(this, "Matikan", Ui.CARD, 0xFFFF5C6C);
        stop.setOnClickListener(v -> stopSelf());
        panel.addView(stop, Ui.row(this));
        root.addView(panel, new LinearLayout.LayoutParams(Ui.dp(this, 270), -2));

        params = new WindowManager.LayoutParams(-2, -2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.y = Ui.dp(this, 80);

        final float[] start = new float[4];
        final boolean[] dragged = new boolean[1];
        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        bubble.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                start[0] = e.getRawX();
                start[1] = e.getRawY();
                start[2] = params.x;
                start[3] = params.y;
                dragged[0] = false;
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                float dx = e.getRawX() - start[0], dy = e.getRawY() - start[1];
                if (dragged[0] || Math.hypot(dx, dy) > slop) {
                    dragged[0] = true;
                    params.x = (int) (start[2] + dx);
                    params.y = (int) (start[3] + dy);
                    wm.updateViewLayout(root, params);
                }
            } else if (e.getAction() == MotionEvent.ACTION_UP && !dragged[0]) {
                panel.setVisibility(panel.getVisibility() == View.GONE ? View.VISIBLE : View.GONE);
            }
            return true;
        });
        wm.addView(root, params);
    }

    private void tick() {
        try {
            String top = Root.run("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'");
            if (top != null && top.contains(" " + game + "/")) {
                seen = true;
                away = 0;
            } else if (seen || System.currentTimeMillis() - started > 30000) {
                // About 8 seconds away from the game ends the session.
                if (++away >= 4) {
                    main.post(this::stopSelf);
                    return;
                }
            }
            String raw = Tuner.stats();
            if (raw != null) {
                String text = format(raw);
                main.post(() -> stats.setText(text));
            }
        } catch (RuntimeException e) {
            android.util.Log.w("GameSpace", e);
        }
    }

    private static String format(String raw) {
        String[] p = raw.split("\\|", -1);
        if (p.length < 5) return raw;
        return "CPU  " + num(p[0]) / 1000 + " MHz\n"
                + "GPU  " + num(p[1]) / 1000000 + " MHz  " + p[2].replace(" ", "") + "\n"
                + "Suhu baterai  " + num(p[3]) / 10.0 + " °C\n"
                + "RAM kosong  " + num(p[4]) / 1024 + " MB";
    }

    private static long num(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        if (worker != null) {
            // Runs after any queued mode change, so the restore always wins.
            worker.execute(() -> Tuner.restore(this));
            worker.shutdown();
            worker = null;
        }
        if (root != null) wm.removeView(root);
        root = null;
        super.onDestroy();
    }
}
