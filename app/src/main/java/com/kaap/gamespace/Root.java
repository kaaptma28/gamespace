package com.kaap.gamespace;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** One long-lived su shell. Always call from a background thread. */
final class Root {
    private static final String END = "__GS_END__";
    private static Process proc;
    private static BufferedReader in;
    private static OutputStream out;

    static synchronized String run(String cmd) {
        try {
            if (proc == null) {
                proc = new ProcessBuilder("su").redirectErrorStream(true).start();
                in = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8));
                out = proc.getOutputStream();
            }
            out.write((cmd + "\necho " + END + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = in.readLine()) != null) {
                if (line.endsWith(END)) {
                    sb.append(line, 0, line.length() - END.length());
                    return sb.toString().trim();
                }
                sb.append(line).append('\n');
            }
            close();
        } catch (IOException e) {
            close();
        }
        return null;
    }

    static boolean available() {
        String r = run("id -u");
        return "0".equals(r);
    }

    private static void close() {
        if (proc != null) proc.destroy();
        proc = null;
    }
}
