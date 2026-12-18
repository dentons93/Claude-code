package app.mediaremote;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.MediaMetadata;
import android.media.VolumeProvider;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Keeps a media session and a media notification alive, so that Android shows
 * Media Remote's controls on the lock screen and in the notification shade,
 * usable without unlocking the phone.
 */
public class RemoteService extends Service {
    static final String CHANNEL_ID = "controls";
    static final int NOTIFICATION_ID = 1;
    static final String ACTION_KEY = "app.mediaremote.action.KEY";
    static final String ACTION_REFRESH = "app.mediaremote.action.REFRESH";
    static final String EXTRA_KEY = "key";
    static final String CUSTOM_BACK10 = "back10";
    static final String CUSTOM_FWD10 = "fwd10";

    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final AtomicInteger inFlight = new AtomicInteger();
    private Handler main;
    private MediaSession session;
    private boolean playing = true;
    private String status = "";

    private final Runnable restoreStatus = new Runnable() {
        @Override
        public void run() {
            setStatus("Connected to " + Connection.pcName(RemoteService.this));
        }
    };

    // ------------------------------------------------------------ start / stop

    static void start(Context c) {
        startWith(c, null);
    }

    /** Re-reads the settings (e.g. the phone-volume-buttons option). */
    static void refresh(Context c) {
        startWith(c, ACTION_REFRESH);
    }

    static void stop(Context c) {
        c.stopService(new Intent(c, RemoteService.class));
    }

    private static void startWith(Context c, String action) {
        Intent i = new Intent(c, RemoteService.class);
        if (action != null) {
            i.setAction(action);
        }
        if (Build.VERSION.SDK_INT >= 26) {
            c.startForegroundService(i);
        } else {
            c.startService(i);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        main = new Handler(Looper.getMainLooper());
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "PC controls", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Media Remote controls on the lock screen and in the notification shade");
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
        status = "Connected to " + Connection.pcName(this);
        session = new MediaSession(this, "MediaRemote");
        session.setCallback(callback, main);
        // Needed only below Android 8; ignored (deprecated) above.
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setSessionActivity(openApp());
        applyVolumeMode();
        updateSession();
        session.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // After startForegroundService() this must be called every time.
        startForegroundCompat(buildNotification());
        if (intent != null) {
            String a = intent.getAction();
            if (ACTION_KEY.equals(a)) {
                send(intent.getStringExtra(EXTRA_KEY));
            } else if (ACTION_REFRESH.equals(a)) {
                applyVolumeMode();
                setStatus("Connected to " + Connection.pcName(this));
            }
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        session.setActive(false);
        session.release();
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(Service.STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        net.shutdownNow();
        super.onDestroy();
    }

    private void startForegroundCompat(Notification n) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, n);
        }
    }

    // ------------------------------------------------------------ media session

    private final MediaSession.Callback callback = new MediaSession.Callback() {
        @Override
        public void onPlay() {
            send("playpause");
        }

        @Override
        public void onPause() {
            send("playpause");
        }

        @Override
        public void onSkipToNext() {
            send("next");
        }

        @Override
        public void onSkipToPrevious() {
            send("prev");
        }

        @Override
        public void onRewind() {
            send("pot_back10");
        }

        @Override
        public void onFastForward() {
            send("pot_fwd10");
        }

        @Override
        public void onStop() {
            // Some phones call "stop" when the player is swiped away: just
            // remove the controls, never stop the video on the PC.
            stopSelf();
        }

        @Override
        public void onCustomAction(String action, Bundle extras) {
            if (CUSTOM_BACK10.equals(action)) {
                send("pot_back10");
            } else if (CUSTOM_FWD10.equals(action)) {
                send("pot_fwd10");
            }
        }
    };

    /** Phone volume buttons: PC volume (remote playback) or phone volume. */
    private void applyVolumeMode() {
        if (Connection.prefs(this).getBoolean("hwvol", true)) {
            session.setPlaybackToRemote(new VolumeProvider(VolumeProvider.VOLUME_CONTROL_RELATIVE, 100, 50) {
                @Override
                public void onAdjustVolume(int direction) {
                    if (direction > 0) {
                        send("volup");
                    } else if (direction < 0) {
                        send("voldown");
                    }
                }
            });
        } else {
            session.setPlaybackToLocal(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build());
        }
    }

    private void updateSession() {
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SKIP_TO_NEXT;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        PlaybackState.PLAYBACK_POSITION_UNKNOWN, playing ? 1f : 0f)
                .addCustomAction(new PlaybackState.CustomAction.Builder(CUSTOM_BACK10, "Back 10 s", R.drawable.ic_back10).build())
                .addCustomAction(new PlaybackState.CustomAction.Builder(CUSTOM_FWD10, "Forward 10 s", R.drawable.ic_fwd10).build())
                .build());
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Media Remote")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, status)
                .build());
    }

    // ------------------------------------------------------------ notification

    private PendingIntent openApp() {
        // The full remote: it can open over the lock screen (showWhenLocked),
        // so tapping the lock-screen player does not ask to unlock.
        Intent i = new Intent(this, LockRemoteActivity.class);
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification.Action action(int icon, String title, String key) {
        Intent i = new Intent(this, RemoteService.class).setAction(ACTION_KEY).putExtra(EXTRA_KEY, key);
        PendingIntent pi = PendingIntent.getService(this, key.hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), title, pi).build();
    }

    @SuppressWarnings("deprecation")
    private Notification buildNotification() {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        // Up to Android 12 these five actions are the buttons; from Android 13
        // the system builds the buttons from the media session instead.
        b.setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("Media Remote")
                .setContentText(status)
                .setContentIntent(openApp())
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setOngoing(true)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .addAction(action(R.drawable.ic_back10, "Back 10 s", "pot_back10"))
                .addAction(action(R.drawable.ic_prev, "Previous", "prev"))
                .addAction(action(playing ? R.drawable.ic_pause : R.drawable.ic_play, "Play/pause", "playpause"))
                .addAction(action(R.drawable.ic_next, "Next", "next"))
                .addAction(action(R.drawable.ic_fwd10, "Forward 10 s", "pot_fwd10"))
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(1, 2, 3));
        return b.build();
    }

    private void refreshUi() {
        updateSession();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(NOTIFICATION_ID, buildNotification());
    }

    private void setStatus(String s) {
        if (!s.equals(status)) {
            status = s;
            refreshUi();
        }
    }

    // ------------------------------------------------------------ sending

    private void send(final String key) {
        if (key == null || inFlight.get() >= 3) {
            return;
        }
        if ("playpause".equals(key)) {
            playing = !playing; // immediate feedback on the button
            refreshUi();
        }
        inFlight.incrementAndGet();
        net.execute(new Runnable() {
            @Override
            public void run() {
                RemoteClient.Result r;
                try {
                    r = Connection.send(RemoteService.this, key);
                } finally {
                    inFlight.decrementAndGet();
                }
                final RemoteClient.Result fr = r;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        onResult(fr);
                    }
                });
            }
        });
    }

    private void onResult(RemoteClient.Result r) {
        main.removeCallbacks(restoreStatus);
        String name = Connection.pcName(this);
        if (r.ok()) {
            setStatus("Connected to " + name);
            return;
        }
        String err = r.error();
        switch (r.status) {
            case RemoteClient.UNREACHABLE:
                setStatus("Can't reach " + name);
                return;
            case 401:
                setStatus("Wrong PIN: open the app");
                return;
            case 429:
                setStatus("Too many wrong PINs: wait 5 minutes");
                return;
            default:
                // e.g. "PotPlayer is not open on the PC": show it for a while
                setStatus(err != null ? err : "PC error " + r.status);
                main.postDelayed(restoreStatus, 4000);
        }
    }
}
