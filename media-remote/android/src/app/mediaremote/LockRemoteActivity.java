package app.mediaremote;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The full remote, allowed to open over the lock screen (showWhenLocked in
 * the manifest): Android opens it without unlocking when the lock-screen
 * player is tapped. It has only the buttons; settings stay in MainActivity,
 * which needs the phone unlocked.
 */
public class LockRemoteActivity extends Activity {
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView status;

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT < 27) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        }
        getWindow().setStatusBarColor(Panel.BG);
        getWindow().setNavigationBarColor(Panel.BG);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Connection.configured(this)) {
            setStatus(0, "Connected to " + Connection.pcName(this));
        } else {
            setStatus(-1, "Not set up yet: unlock the phone and open Media Remote");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        main.removeCallbacksAndMessages(null);
        net.shutdownNow();
    }

    private int dp(float v) {
        return Panel.dp(this, v);
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Panel.BG);
        scroll.setFitsSystemWindows(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(20));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Media Remote");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView close = new TextView(this);
        close.setText("\u2715");
        close.setContentDescription("Close");
        close.setTextColor(Color.WHITE);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        close.setPadding(dp(16), dp(4), dp(8), dp(4));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        header.addView(close);
        root.addView(header);

        status = new TextView(this);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        status.setPadding(0, dp(2), 0, dp(4));
        root.addView(status);

        Panel.addControls(this, root, new Panel.Sender() {
            @Override
            public void send(String key) {
                sendKey(key);
            }
        }, 1f);

        TextView settings = new TextView(this);
        settings.setText("Settings and PC pairing: open the app (asks to unlock)");
        settings.setTextColor(Panel.ACCENT_DOWN);
        settings.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        settings.setPadding(dp(4), dp(18), dp(4), dp(8));
        settings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openApp();
            }
        });
        root.addView(settings);
        return scroll;
    }

    /** state: 1 ok, 0 neutral, -1 problem. */
    private void setStatus(int state, String text) {
        status.setTextColor(state < 0 ? 0xFFE5534B : state > 0 ? 0xFF35D07F : Panel.MUTED_TEXT);
        status.setText(text);
    }

    private void openApp() {
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && km != null && km.isKeyguardLocked()) {
            km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                @Override
                public void onDismissSucceeded() {
                    startMain();
                }
            });
        } else {
            startMain();
        }
    }

    private void startMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    private void sendKey(final String key) {
        if (!Connection.configured(this)) {
            setStatus(-1, "Not set up yet: unlock the phone and open Media Remote");
            return;
        }
        if (inFlight.get() >= 3) {
            return; // the PC is not answering: do not pile up (held volume)
        }
        inFlight.incrementAndGet();
        net.execute(new Runnable() {
            @Override
            public void run() {
                RemoteClient.Result r;
                try {
                    r = Connection.send(LockRemoteActivity.this, key);
                } finally {
                    inFlight.decrementAndGet();
                }
                final String problem = Connection.problem(LockRemoteActivity.this, r);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        if (problem == null) {
                            setStatus(1, "Connected to " + Connection.pcName(LockRemoteActivity.this));
                        } else {
                            setStatus(-1, problem);
                        }
                    }
                });
            }
        });
    }

    private boolean hwVolume() {
        return Connection.prefs(this).getBoolean("hwvol", true);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (hwVolume() && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            sendKey(keyCode == KeyEvent.KEYCODE_VOLUME_UP ? "volup" : "voldown");
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (hwVolume() && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }
}
