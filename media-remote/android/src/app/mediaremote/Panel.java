package app.mediaremote;

import android.content.Context;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The remote's buttons, shared by the main screen and the lock-screen remote. */
final class Panel {
    static final int BG = 0xFF0F1419;
    static final int TILE = 0xFF1E2630;
    static final int TILE_DOWN = 0xFF34414F;
    static final int ACCENT = 0xFF1FA89A;
    static final int ACCENT_DOWN = 0xFF2CC9B8;
    static final int POT = 0xFF33368F;
    static final int POT_DOWN = 0xFF4A4FD0;
    static final int MUTED_TEXT = 0xFF8A96A3;

    interface Sender {
        void send(String key);
    }

    private final Context c;
    private final Sender sender;
    private final float scale;

    private Panel(Context c, Sender sender, float scale) {
        this.c = c;
        this.sender = sender;
        this.scale = scale;
    }

    /** Adds the PLAYER, VOLUME and POTPLAYER sections; tile heights times scale. */
    static void addControls(Context c, LinearLayout root, Sender sender, float scale) {
        new Panel(c, sender, scale).add(root);
    }

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static TextView section(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(MUTED_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setLetterSpacing(0.12f);
        t.setPadding(dp(c, 4), dp(c, 14), 0, dp(c, 4));
        return t;
    }

    private void add(LinearLayout root) {
        root.addView(section(c, "PLAYER"));
        LinearLayout r1 = row();
        r1.addView(key(IconButton.PREV, null, null, TILE, TILE_DOWN, "prev", false), weight(1, 120));
        r1.addView(key(IconButton.PLAY_PAUSE, null, null, ACCENT, ACCENT_DOWN, "playpause", false), weight(1.4f, 120));
        r1.addView(key(IconButton.NEXT, null, null, TILE, TILE_DOWN, "next", false), weight(1, 120));
        root.addView(r1);
        LinearLayout r2 = row();
        r2.addView(key(IconButton.STOP, null, "Stop", TILE, TILE_DOWN, "stop", false), weight(1, 84));
        root.addView(r2);

        root.addView(section(c, "VOLUME  (PC)"));
        LinearLayout r3 = row();
        r3.addView(key(IconButton.VOL_DOWN, null, null, TILE, TILE_DOWN, "voldown", true), weight(1, 96));
        r3.addView(key(IconButton.MUTE, null, null, TILE, TILE_DOWN, "mute", false), weight(1, 96));
        r3.addView(key(IconButton.VOL_UP, null, null, TILE, TILE_DOWN, "volup", true), weight(1, 96));
        root.addView(r3);

        root.addView(section(c, "POTPLAYER"));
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
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private LinearLayout.LayoutParams weight(float w, int heightDp) {
        return new LinearLayout.LayoutParams(0, dp(c, heightDp * scale), w);
    }

    private IconButton key(int icon, String text, String caption, int color, int down, final String name, boolean repeat) {
        IconButton b = new IconButton(c, icon, text, caption, color, down);
        b.setRepeat(repeat);
        b.setOnFire(new IconButton.OnFire() {
            @Override
            public void onFire() {
                sender.send(name);
            }
        });
        return b;
    }
}
