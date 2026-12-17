package personal.cartalk;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.SystemClock;

/** Whether the phone is connected to Android Auto, from Android Auto's own public status. */
final class Car {
    private static final Uri STATUS = Uri.parse("content://androidx.car.app.connection");
    private final Context context;
    private long checkedAt = -100000;
    private boolean connected;

    Car(Context c) { context = c; }

    /** Asks Android Auto again instead of trusting an answer from up to three seconds ago. */
    boolean connectedNow() {
        checkedAt = -100000;
        return connected();
    }

    boolean connected() {
        long now = SystemClock.elapsedRealtime();
        if (now - checkedAt < 3000) return connected;
        checkedAt = now;
        boolean is = false;
        Cursor c = null;
        try {
            c = context.getContentResolver().query(STATUS, new String[] {"CarConnectionState"}, null, null, null);
            if (c != null && c.moveToNext()) {
                int i = c.getColumnIndex("CarConnectionState");
                is = i >= 0 && c.getInt(i) != 0;
            }
        } catch (RuntimeException e) {
            Report.add("Car status unavailable: " + e);
        } finally {
            if (c != null) c.close();
        }
        if (is != connected) Report.add(is ? "Connected to Android Auto" : "Not connected to Android Auto");
        connected = is;
        return is;
    }
}
