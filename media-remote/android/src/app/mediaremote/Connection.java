package app.mediaremote;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;

/** Sends a key to the saved PC; used by the lock-screen controls. */
final class Connection {
    static final String PREFS = "remote";

    private Connection() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean configured(Context c) {
        SharedPreferences p = prefs(c);
        return p.getString("host", null) != null && p.getString("pin", null) != null;
    }

    static String pcName(Context c) {
        SharedPreferences p = prefs(c);
        String n = p.getString("name", null);
        return n != null ? n : p.getString("host", "the PC");
    }

    /** A short message for a failed command, or null if it worked. */
    static String problem(Context c, RemoteClient.Result r) {
        if (r.ok()) {
            return null;
        }
        switch (r.status) {
            case RemoteClient.UNREACHABLE:
                return "Can't reach " + pcName(c);
            case 401:
                return "Wrong PIN: open the app to connect again";
            case 429:
                return "Too many wrong PINs: wait 5 minutes";
            default:
                String err = r.error();
                return err != null ? err : "PC error " + r.status;
        }
    }

    /**
     * Blocking: call off the main thread. If the PC does not answer, looks
     * for a PC with the same name (its address may have changed) and retries.
     */
    static RemoteClient.Result send(Context c, String key) {
        SharedPreferences p = prefs(c);
        String host = p.getString("host", null);
        int port = p.getInt("port", RemoteClient.DEFAULT_HTTP_PORT);
        String pin = p.getString("pin", null);
        String name = p.getString("name", null);
        if (host == null || pin == null) {
            return new RemoteClient.Result(401, null);
        }
        RemoteClient.Result r = RemoteClient.key(host, port, pin, key);
        if (r.status == RemoteClient.UNREACHABLE && name != null) {
            try {
                List<RemoteClient.Pc> pcs = RemoteClient.discover(1200);
                for (RemoteClient.Pc pc : pcs) {
                    if (pc.name.equals(name)) {
                        p.edit().putString("host", pc.host).putInt("port", pc.port).apply();
                        r = RemoteClient.key(pc.host, pc.port, pin, key);
                        break;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return r;
    }
}
