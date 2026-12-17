package com.kaap.gamespace;

import android.content.Context;
import android.content.SharedPreferences;

/** CPU/GPU modes. Original values are saved before the first change and written back by restore(). */
final class Tuner {
    static final String[] NAMES = {"Hemat", "Seimbang", "Performa", "Turbo"};
    static final int[] COLORS = {0xFF4FC3F7, 0xFF35E0A1, 0xFFFFB74D, 0xFFFF5C6C};

    private static final String CPU = "/sys/devices/system/cpu/cpufreq/policy*";
    private static final String GPU = "/sys/class/kgsl/kgsl-3d0/devfreq";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("gs", Context.MODE_PRIVATE);
    }

    private static void save(Context c) {
        if (prefs(c).contains("restore")) return;
        String script = Root.run(
                "for p in " + CPU + "; do "
              + "echo \"echo $(cat $p/scaling_governor) > $p/scaling_governor;\"; "
              + "echo \"echo $(cat $p/scaling_min_freq) > $p/scaling_min_freq;\"; done; "
              + "[ -r " + GPU + "/min_freq ] && echo \"echo $(cat " + GPU + "/min_freq) > " + GPU + "/min_freq;\"");
        if (script != null && !script.isEmpty()) prefs(c).edit().putString("restore", script).commit();
    }

    static synchronized void apply(Context c, int mode) {
        save(c);
        // powersave pins the lowest clock and stutters in games, so Hemat uses conservative.
        String gov = mode == 0 ? "conservative" : mode == 3 ? "performance" : "schedutil";
        StringBuilder s = new StringBuilder("for p in " + CPU + "; do ");
        s.append("grep -qw ").append(gov).append(" $p/scaling_available_governors && echo ")
         .append(gov).append(" > $p/scaling_governor; ");
        // Performa keeps schedutil but raises the floor to half of the maximum clock.
        if (mode == 2) s.append("echo $(( $(cat $p/cpuinfo_max_freq) / 2 )) > $p/scaling_min_freq; ");
        else s.append("cat $p/cpuinfo_min_freq > $p/scaling_min_freq; ");
        s.append("done; ");
        s.append("if [ -w ").append(GPU).append("/min_freq ]; then F=$(tr ' ' '\\n' < ")
         .append(GPU).append("/available_frequencies | grep . | sort -n); ");
        String pick = mode == 3 ? "tail -n 1" : "head -n 1";
        s.append("echo \"$F\" | ").append(pick).append(" > ").append(GPU).append("/min_freq; fi");
        Root.run(s.toString());
    }

    static synchronized void restore(Context c) {
        String script = prefs(c).getString("restore", null);
        if (script == null) return;
        if (Root.run(script.replace('\n', ' ')) != null) prefs(c).edit().remove("restore").commit();
    }

    /** scale 100 = native. Package names come from PackageManager. */
    static String downscale(String pkg, int scale) {
        if (scale >= 100) return Root.run("cmd game reset " + pkg);
        String v = "0." + (scale / 10);
        if (scale % 10 != 0) v = "0." + scale;
        return Root.run("cmd game set --mode 2 --downscale " + v + " " + pkg + " && cmd game mode 2 " + pkg);
    }

    /** CPU max kHz | GPU Hz | GPU busy | battery temp (0.1 C) | free RAM kB */
    static String stats() {
        return Root.run(
                "m=0; for f in " + CPU + "/scaling_cur_freq; do v=$(cat $f); [ $v -gt $m ] && m=$v; done; "
              + "echo \"$m|$(cat " + GPU + "/cur_freq 2>/dev/null)"
              + "|$(cat /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage 2>/dev/null)"
              + "|$(cat /sys/class/power_supply/battery/temp 2>/dev/null)"
              + "|$(awk '/MemAvailable/{print $2}' /proc/meminfo)\"");
    }
}
