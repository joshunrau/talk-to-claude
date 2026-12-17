package personal.cartalk;

import android.util.Log;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** A short log kept in memory only. It leaves the phone only if you press "Share report". */
final class Report {
    private static final int MAX = 250;
    private static final ArrayDeque<String> LINES = new ArrayDeque<String>();

    private Report() {}

    static synchronized void add(String line) {
        Log.i("TalkToClaude", line);
        if (LINES.size() >= MAX) LINES.removeFirst();
        LINES.addLast(new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date()) + "  " + line);
    }

    static synchronized String text() {
        StringBuilder b = new StringBuilder();
        for (String l : LINES) b.append(l).append('\n');
        return b.length() == 0 ? "(nothing yet)\n" : b.toString();
    }
}
