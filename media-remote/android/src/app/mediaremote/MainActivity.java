package app.mediaremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends Activity {
    private static final int BG = 0xFF0F1419;
    private static final int TILE = 0xFF1E2630;
    private static final int TILE_DOWN = 0xFF34414F;
    private static final int ACCENT = 0xFF1FA89A;
    private static final int ACCENT_DOWN = 0xFF2CC9B8;
    private static final int POT = 0xFF33368F;
    private static final int POT_DOWN = 0xFF4A4FD0;
    private static final int MUTED_TEXT = 0xFF8A96A3;

    private SharedPreferences prefs;
    private volatile String host;
    private volatile int port;
    private volatile String pin;
    private volatile String pcName;
    private boolean hwVolume;
    private boolean lockControls;

    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final AtomicInteger inFlight = new AtomicInteger();
    private TextView statusText;
    private View statusDot;
    private AlertDialog connectDialog;
    private long lastToastAt = -100000;

    // ------------------------------------------------------------------ setup

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("remote", MODE_PRIVATE);
        host = prefs.getString("host", null);
        port = prefs.getInt("port", RemoteClient.DEFAULT_HTTP_PORT);
        pin = prefs.getString("pin", null);
        pcName = prefs.getString("name", null);
        hwVolume = prefs.getBoolean("hwvol", true);
        lockControls = prefs.getBoolean("lockctl", true);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        // the lock-screen controls may have found the PC at a new address
        host = prefs.getString("host", null);
        port = prefs.getInt("port", RemoteClient.DEFAULT_HTTP_PORT);
        pin = prefs.getString("pin", null);
        pcName = prefs.getString("name", null);
        if (host != null && pin != null && lockControls) {
            startLockControls();
        }
        if (host == null || pin == null) {
            setStatus(0, "Not connected: tap here to connect");
            showConnectDialog(null);
        } else {
            checkConnection();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        net.shutdownNow();
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        scroll.setFitsSystemWindows(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(24));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("Media Remote");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        root.addView(title);

        // status row: coloured dot + text, tap to (re)connect
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(0, dp(6), 0, dp(10));
        statusDot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotLp.rightMargin = dp(8);
        statusRow.addView(statusDot, dotLp);
        statusText = new TextView(this);
        statusText.setTextColor(MUTED_TEXT);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        statusRow.addView(statusText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView change = new TextView(this);
        change.setText("Change PC");
        change.setTextColor(ACCENT_DOWN);
        change.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        change.setPadding(dp(12), dp(6), dp(4), dp(6));
        statusRow.addView(change);
        statusText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (host != null && pin != null) {
                    checkConnection();
                } else {
                    showConnectDialog(null);
                }
            }
        });
        change.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showConnectDialog(null);
            }
        });
        root.addView(statusRow);

        root.addView(section("PLAYER"));
        LinearLayout r1 = row();
        r1.addView(key(IconButton.PREV, null, null, TILE, TILE_DOWN, "prev", false), weight(1, 120));
        r1.addView(key(IconButton.PLAY_PAUSE, null, null, ACCENT, ACCENT_DOWN, "playpause", false), weight(1.4f, 120));
        r1.addView(key(IconButton.NEXT, null, null, TILE, TILE_DOWN, "next", false), weight(1, 120));
        root.addView(r1);
        LinearLayout r2 = row();
        r2.addView(key(IconButton.STOP, null, "Stop", TILE, TILE_DOWN, "stop", false), weight(1, 84));
        root.addView(r2);

        root.addView(section("VOLUME  (PC)"));
        LinearLayout r3 = row();
        r3.addView(key(IconButton.VOL_DOWN, null, null, TILE, TILE_DOWN, "voldown", true), weight(1, 96));
        r3.addView(key(IconButton.MUTE, null, null, TILE, TILE_DOWN, "mute", false), weight(1, 96));
        r3.addView(key(IconButton.VOL_UP, null, null, TILE, TILE_DOWN, "volup", true), weight(1, 96));
        root.addView(r3);

        root.addView(section("POTPLAYER"));
        LinearLayout r4 = row();
        r4.addView(key(IconButton.TEXT, "\u221230", "seconds", POT, POT_DOWN, "pot_back30", false), weight(1, 88));
        r4.addView(key(IconButton.TEXT, "\u221210", "seconds", POT, POT_DOWN, "pot_back10", false), weight(1, 88));
        r4.addView(key(IconButton.TEXT, "+10", "seconds", POT, POT_DOWN, "pot_fwd10", false), weight(1, 88));
        r4.addView(key(IconButton.TEXT, "+30", "seconds", POT, POT_DOWN, "pot_fwd30", false), weight(1, 88));
        root.addView(r4);
        LinearLayout r5 = row();
        r5.addView(key(IconButton.FULLSCREEN, null, "Full screen", POT, POT_DOWN, "pot_fullscreen", false), weight(1, 96));
        r5.addView(key(IconButton.TEXT, "Alt+H", "Subtitles", POT, POT_DOWN, "pot_subs", false), weight(1, 96));
        r5.addView(key(IconButton.TEXT, ",", "Sub sync", POT, POT_DOWN, "pot_comma", true), weight(1, 96));
        r5.addView(key(IconButton.TEXT, ".", "Sub sync", POT, POT_DOWN, "pot_dot", true), weight(1, 96));
        root.addView(r5);
        TextView potNote = new TextView(this);
        potNote.setText("These buttons work only on PotPlayer. Seeking reaches it even behind other windows; "
                + "full screen and the subtitle keys bring it to the front first.");
        potNote.setTextColor(MUTED_TEXT);
        potNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        potNote.setPadding(dp(4), dp(2), dp(4), dp(12));
        root.addView(potNote);

        CheckBox lock = new CheckBox(this);
        lock.setText("Controls on the lock screen and in the notifications (play/pause, previous, next, \u221210 s, +10 s)");
        lock.setTextColor(MUTED_TEXT);
        lock.setChecked(lockControls);
        lock.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                lockControls = checked;
                prefs.edit().putBoolean("lockctl", checked).apply();
                if (!checked) {
                    RemoteService.stop(MainActivity.this);
                } else if (host != null && pin != null) {
                    startLockControls();
                }
            }
        });
        root.addView(lock);

        CheckBox hw = new CheckBox(this);
        hw.setText("Phone volume buttons change the PC volume");
        hw.setTextColor(MUTED_TEXT);
        hw.setChecked(hwVolume);
        hw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                hwVolume = checked;
                prefs.edit().putBoolean("hwvol", checked).apply();
                if (lockControls && host != null && pin != null) {
                    startLockControls(); // re-reads the option
                }
            }
        });
        root.addView(hw);
        return scroll;
    }

    private TextView section(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(MUTED_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setLetterSpacing(0.12f);
        t.setPadding(dp(4), dp(14), 0, dp(4));
        return t;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private LinearLayout.LayoutParams weight(float w, int heightDp) {
        return new LinearLayout.LayoutParams(0, dp(heightDp), w);
    }

    private IconButton key(int icon, String text, String caption, int color, int down, final String name, boolean repeat) {
        IconButton b = new IconButton(this, icon, text, caption, color, down);
        b.setRepeat(repeat);
        b.setOnFire(new IconButton.OnFire() {
            @Override
            public void onFire() {
                sendKey(name);
            }
        });
        return b;
    }

    // ------------------------------------------------------------------ status

    /** state: 1 connected, 0 unknown/connecting, -1 unreachable. */
    private void setStatus(int state, String text) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(state > 0 ? 0xFF35D07F : state < 0 ? 0xFFE5534B : 0xFF6B7785);
        statusDot.setBackground(d);
        statusText.setText(text);
    }

    private String pcLabel() {
        return pcName != null ? pcName : host;
    }

    private void toast(String s) {
        long now = SystemClock.uptimeMillis();
        if (now - lastToastAt < 2500) {
            return;
        }
        lastToastAt = now;
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /** Shows the controls on the lock screen / in the notification shade. */
    private void startLockControls() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean("askedNotif", false)) {
            // Media controls are shown even without it, but ask once so the
            // notification also appears in the shade.
            prefs.edit().putBoolean("askedNotif", true).apply();
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        try {
            RemoteService.refresh(this);
        } catch (RuntimeException e) {
            toast("Could not show the lock-screen controls: " + e.getMessage());
        }
    }

    private void saveConnection(String h, int p, String pinValue, String name) {
        host = h;
        port = p;
        pin = pinValue;
        pcName = name;
        prefs.edit().putString("host", h).putInt("port", p).putString("pin", pinValue)
                .putString("name", name).apply();
    }

    /**
     * The PC's address can change (e.g. after a reboot). Look for a PC with
     * the same name on the network and switch to it. Runs off the UI thread.
     */
    private boolean rediscover() {
        final String name = pcName;
        if (name == null) {
            return false;
        }
        try {
            List<RemoteClient.Pc> pcs = RemoteClient.discover(1200);
            for (final RemoteClient.Pc pc : pcs) {
                if (pc.name.equals(name)) {
                    if (!pc.host.equals(host) || pc.port != port) {
                        final String p = pin;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                saveConnection(pc.host, pc.port, p, pc.name);
                            }
                        });
                        host = pc.host;
                        port = pc.port;
                    }
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private void checkConnection() {
        setStatus(0, "Connecting to " + pcLabel() + "...");
        net.execute(new Runnable() {
            @Override
            public void run() {
                RemoteClient.Result r = RemoteClient.auth(host, port, pin);
                if (r.status == RemoteClient.UNREACHABLE && rediscover()) {
                    r = RemoteClient.auth(host, port, pin);
                }
                final RemoteClient.Result fr = r;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        if (fr.ok()) {
                            setStatus(1, "Connected to " + pcLabel());
                        } else if (fr.status == 401) {
                            setStatus(-1, "Wrong PIN: tap Change PC");
                            showConnectDialog("The PIN on the PC has changed: type it again.");
                        } else if (fr.status == 429) {
                            setStatus(-1, "Too many wrong PINs: wait 5 minutes");
                        } else {
                            setStatus(-1, "Can't reach " + pcLabel() + ": tap to retry");
                        }
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------ keys

    private void sendKey(final String name) {
        if (host == null || pin == null) {
            showConnectDialog(null);
            return;
        }
        // While the PC does not answer, do not pile up requests (held volume).
        if (inFlight.get() >= 3) {
            return;
        }
        inFlight.incrementAndGet();
        net.execute(new Runnable() {
            @Override
            public void run() {
                RemoteClient.Result r;
                try {
                    r = RemoteClient.key(host, port, pin, name);
                    if (r.status == RemoteClient.UNREACHABLE && rediscover()) {
                        r = RemoteClient.key(host, port, pin, name);
                    }
                } finally {
                    inFlight.decrementAndGet();
                }
                final RemoteClient.Result fr = r;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing()) {
                            onKeyResult(fr);
                        }
                    }
                });
            }
        });
    }

    private void onKeyResult(RemoteClient.Result r) {
        if (r.ok()) {
            setStatus(1, "Connected to " + pcLabel());
            return;
        }
        String err = r.error();
        switch (r.status) {
            case RemoteClient.UNREACHABLE:
                setStatus(-1, "Can't reach " + pcLabel() + ": tap to retry");
                toast("Can't reach the PC. Is Media Remote running there, on the same Wi-Fi?");
                break;
            case 401:
                setStatus(-1, "Wrong PIN: tap Change PC");
                showConnectDialog("The PIN on the PC has changed: type it again.");
                break;
            case 429:
                setStatus(-1, "Too many wrong PINs: wait 5 minutes");
                break;
            case 409:
                toast(err != null ? err : "The PC could not do it");
                break;
            default:
                toast("PC error " + r.status + (err != null ? ": " + err : ""));
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (hwVolume && host != null && pin != null && connectDialog == null) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                sendKey("volup");
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                sendKey("voldown");
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (hwVolume && host != null && pin != null && connectDialog == null
                && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    // ------------------------------------------------------------------ connect dialog

    private void showConnectDialog(String message) {
        if (connectDialog != null || isFinishing()) {
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(8), dp(22), 0);

        final TextView foundLabel = new TextView(this);
        foundLabel.setText("Searching for PCs running Media Remote...");
        box.addView(foundLabel);
        final ProgressBar spinner = new ProgressBar(this);
        box.addView(spinner, new LinearLayout.LayoutParams(dp(32), dp(32)));
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);
        final Button again = new Button(this);
        again.setText("Search again");
        box.addView(again);

        final EditText ip = new EditText(this);
        ip.setHint("PC IP address, e.g. 192.168.1.20");
        ip.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ip.setSingleLine(true);
        if (host != null) {
            ip.setText(port == RemoteClient.DEFAULT_HTTP_PORT ? host : host + ":" + port);
        }
        box.addView(ip);

        final EditText pinField = new EditText(this);
        pinField.setHint("PIN shown on the PC");
        pinField.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pinField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        if (pin != null) {
            pinField.setText(pin);
        }
        box.addView(pinField);

        final TextView error = new TextView(this);
        error.setTextColor(0xFFE5534B);
        error.setPadding(0, dp(6), 0, dp(6));
        if (message != null) {
            error.setText(message);
        }
        box.addView(error);

        final String[] chosenName = {pcName};

        final Runnable search = new Runnable() {
            @Override
            public void run() {
                spinner.setVisibility(View.VISIBLE);
                again.setEnabled(false);
                list.removeAllViews();
                foundLabel.setText("Searching for PCs running Media Remote...");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        List<RemoteClient.Pc> found = null;
                        try {
                            found = RemoteClient.discover(1500);
                        } catch (Exception ignored) {
                        }
                        final List<RemoteClient.Pc> f = found;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (connectDialog == null) {
                                    return;
                                }
                                spinner.setVisibility(View.GONE);
                                again.setEnabled(true);
                                if (f == null || f.isEmpty()) {
                                    foundLabel.setText("No PC found. Check that Media Remote is running on the PC, that both are on the same Wi-Fi, "
                                            + "and that Windows Firewall allows it. You can also type the IP address shown in its tray menu.");
                                    return;
                                }
                                foundLabel.setText("Tap your PC, then type the PIN:");
                                for (final RemoteClient.Pc pc : f) {
                                    Button b = new Button(MainActivity.this);
                                    b.setText(pc.name + "   " + pc.host);
                                    b.setAllCaps(false);
                                    b.setOnClickListener(new View.OnClickListener() {
                                        @Override
                                        public void onClick(View v) {
                                            ip.setText(pc.port == RemoteClient.DEFAULT_HTTP_PORT ? pc.host : pc.host + ":" + pc.port);
                                            chosenName[0] = pc.name;
                                            pinField.requestFocus();
                                        }
                                    });
                                    list.addView(b);
                                }
                                if (f.size() == 1 && ip.getText().length() == 0) {
                                    RemoteClient.Pc only = f.get(0);
                                    ip.setText(only.port == RemoteClient.DEFAULT_HTTP_PORT ? only.host : only.host + ":" + only.port);
                                    chosenName[0] = only.name;
                                }
                            }
                        });
                    }
                }).start();
            }
        };
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                search.run();
            }
        });

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Connect to your PC")
                .setView(sv)
                .setPositiveButton("Connect", null)
                .setNegativeButton("Cancel", null)
                .create();
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                connectDialog = null;
            }
        });
        connectDialog = dlg;
        dlg.show();
        search.run();

        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String addr = ip.getText().toString().trim();
                final String pinValue = pinField.getText().toString().trim();
                if (addr.isEmpty()) {
                    error.setText("Pick your PC from the list or type its IP address.");
                    return;
                }
                if (pinValue.length() != 4) {
                    error.setText("Type the 4-digit PIN shown on the PC (tray icon menu).");
                    return;
                }
                int p = RemoteClient.DEFAULT_HTTP_PORT;
                int colon = addr.lastIndexOf(':');
                if (colon > 0 && addr.indexOf(':') == colon) { // "host:port", not IPv6
                    try {
                        p = Integer.parseInt(addr.substring(colon + 1));
                        addr = addr.substring(0, colon);
                    } catch (NumberFormatException e) {
                        error.setText("The port after ':' is not a number.");
                        return;
                    }
                }
                final String h = addr;
                final int fp = p;
                error.setText("Connecting...");
                final Button ok = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
                ok.setEnabled(false);
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        RemoteClient.Result info = RemoteClient.info(h, fp);
                        final String name = RemoteClient.jsonString(info.body, "name");
                        final String app = RemoteClient.jsonString(info.body, "app");
                        final RemoteClient.Result auth = info.ok() && "MediaRemote".equals(app)
                                ? RemoteClient.auth(h, fp, pinValue) : null;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                ok.setEnabled(true);
                                if (!info.ok()) {
                                    error.setText("Can't reach " + h + ". Check the address, that the phone is on the same Wi-Fi, "
                                            + "and that Windows Firewall allows Media Remote.");
                                } else if (auth == null) {
                                    error.setText("Something answered at " + h + ", but it is not Media Remote.");
                                } else if (auth.ok()) {
                                    saveConnection(h, fp, pinValue, name != null ? name : chosenName[0]);
                                    dlg.dismiss();
                                    setStatus(1, "Connected to " + pcLabel());
                                    if (lockControls) {
                                        startLockControls();
                                    }
                                } else if (auth.status == 401) {
                                    error.setText("Wrong PIN. It is shown in the Media Remote tray menu on the PC.");
                                } else if (auth.status == 429) {
                                    error.setText("Too many wrong PINs: wait 5 minutes and try again.");
                                } else {
                                    error.setText("Unexpected answer from the PC (" + auth.status + ").");
                                }
                            }
                        });
                    }
                }).start();
            }
        });
    }
}
