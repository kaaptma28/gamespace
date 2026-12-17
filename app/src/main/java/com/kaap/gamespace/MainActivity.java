package com.kaap.gamespace;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

public class MainActivity extends Activity {
    private static final int[] SCALES = {100, 90, 80, 70, 60};
    private static final String[] SCALE_NAMES = {"Asli", "90%", "80%", "70%", "60%"};

    private LinearLayout list;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad, pad, pad, pad);
        root.addView(Ui.text(this, "Game Space", 28, Ui.TEXT));
        status = Ui.text(this, "Mengecek root...", 13, Ui.DIM);
        root.addView(status);

        TextView add = Ui.button(this, "+ Tambah game", Ui.CARD, Ui.TEXT);
        add.setOnClickListener(v -> pickApp());
        root.addView(add, Ui.row(this));
        TextView scan = Ui.button(this, "Scan game otomatis", Ui.CARD, Ui.TEXT);
        scan.setOnClickListener(v -> scan());
        root.addView(scan, Ui.row(this));

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list, Ui.row(this));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFitsSystemWindows(true);
        sv.addView(root);
        setContentView(sv);

        if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        new Thread(() -> {
            boolean ok = Root.available();
            if (ok) {
                Root.run("appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow");
                // Leftover from a killed session: put clocks back.
                if (!OverlayService.running) Tuner.restore(this);
            }
            runOnUiThread(() -> status.setText(ok ? "Root aktif"
                    : "Root belum diizinkan. Buka SukiSU > Superuser > nyalakan Game Space, lalu buka ulang app."));
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private Set<String> games() {
        return new HashSet<>(Tuner.prefs(this).getStringSet("games", new HashSet<>()));
    }

    private void saveGames(Set<String> games) {
        Tuner.prefs(this).edit().putStringSet("games", games).apply();
        refresh();
    }

    private String label(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private void refresh() {
        list.removeAllViews();
        TreeMap<String, String> sorted = new TreeMap<>();
        for (String pkg : games()) {
            String name = label(pkg);
            if (name != null) sorted.put(name.toLowerCase() + "|" + pkg, pkg);
        }
        if (sorted.isEmpty()) list.addView(Ui.text(this, "Belum ada game.", 14, Ui.DIM));
        for (String pkg : sorted.values()) list.addView(card(pkg), Ui.row(this));
    }

    private LinearLayout card(String pkg) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(this, Ui.CARD));
        int pad = Ui.dp(this, 12);
        card.setPadding(pad, pad, pad, pad);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        try {
            icon.setImageDrawable(getPackageManager().getApplicationIcon(pkg));
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        head.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        TextView name = Ui.text(this, label(pkg), 17, Ui.TEXT);
        name.setPadding(pad, 0, 0, 0);
        head.addView(name);
        card.addView(head);
        card.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this).setMessage("Hapus " + label(pkg) + " dari daftar?")
                    .setPositiveButton("Hapus", (d, w) -> {
                        new Thread(() -> Tuner.downscale(pkg, 100)).start();
                        Set<String> g = games();
                        g.remove(pkg);
                        saveGames(g);
                    }).setNegativeButton("Batal", null).show();
            return true;
        });

        card.addView(Ui.text(this, "Mode", 12, Ui.DIM), Ui.row(this));
        card.addView(Ui.segments(this, Tuner.NAMES, Tuner.prefs(this).getInt("mode_" + pkg, 1), Tuner.COLORS,
                i -> Tuner.prefs(this).edit().putInt("mode_" + pkg, i).apply()), Ui.row(this));

        card.addView(Ui.text(this, "Skala resolusi", 12, Ui.DIM), Ui.row(this));
        int scale = Tuner.prefs(this).getInt("scale_" + pkg, 100);
        int selected = 0;
        for (int i = 0; i < SCALES.length; i++) if (SCALES[i] == scale) selected = i;
        card.addView(Ui.segments(this, SCALE_NAMES, selected, null,
                i -> Tuner.prefs(this).edit().putInt("scale_" + pkg, SCALES[i]).apply()), Ui.row(this));

        TextView play = Ui.button(this, "Mulai game", 0xFF35E0A1, Ui.BG);
        play.setOnClickListener(v -> play(pkg));
        card.addView(play, Ui.row(this));
        return card;
    }

    private void play(String pkg) {
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) return;
        int mode = Tuner.prefs(this).getInt("mode_" + pkg, 1);
        int scale = Tuner.prefs(this).getInt("scale_" + pkg, 100);
        new Thread(() -> {
            if (!Root.available()) {
                toast("Root belum diizinkan");
                return;
            }
            // Downscale only takes effect on a fresh process.
            Root.run("am force-stop " + pkg);
            String result = Tuner.downscale(pkg, scale);
            if (scale < 100 && result != null && result.matches("(?is).*(error|exception|unknown|not found).*")) {
                toast("Downscale ditolak ROM: " + result.split("\n")[0]);
            }
            Tuner.apply(this, mode);
            runOnUiThread(() -> {
                startForegroundService(new Intent(this, OverlayService.class)
                        .putExtra("pkg", pkg).putExtra("mode", mode));
                startActivity(launch);
            });
        }).start();
    }

    private void toast(String s) {
        runOnUiThread(() -> Toast.makeText(this, s, Toast.LENGTH_LONG).show());
    }

    private List<ApplicationInfo> launchable() {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ApplicationInfo> apps = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            ApplicationInfo a = r.activityInfo.applicationInfo;
            if (!a.packageName.equals(getPackageName()) && seen.add(a.packageName)) apps.add(a);
        }
        apps.sort((a, b) -> pm.getApplicationLabel(a).toString()
                .compareToIgnoreCase(pm.getApplicationLabel(b).toString()));
        return apps;
    }

    private void pickApp() {
        List<ApplicationInfo> apps = launchable();
        CharSequence[] names = new CharSequence[apps.size()];
        boolean[] checked = new boolean[apps.size()];
        Set<String> games = games();
        for (int i = 0; i < apps.size(); i++) {
            names[i] = getPackageManager().getApplicationLabel(apps.get(i));
            checked[i] = games.contains(apps.get(i).packageName);
        }
        new AlertDialog.Builder(this).setTitle("Pilih game")
                .setMultiChoiceItems(names, checked, (d, which, on) -> checked[which] = on)
                .setPositiveButton("Simpan", (d, w) -> {
                    for (int i = 0; i < apps.size(); i++) {
                        if (checked[i]) games.add(apps.get(i).packageName);
                        else games.remove(apps.get(i).packageName);
                    }
                    saveGames(games);
                }).setNegativeButton("Batal", null).show();
    }

    private void scan() {
        Set<String> games = games();
        int before = games.size();
        for (ApplicationInfo a : launchable()) {
            if (a.category == ApplicationInfo.CATEGORY_GAME) games.add(a.packageName);
        }
        saveGames(games);
        toast((games.size() - before) + " game baru ditemukan");
    }
}
