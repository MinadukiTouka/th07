package com.zun.th07;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistent model for the optional on-screen touch buttons, copied from the
 * TH15 port (identical to TH10's revised set except the selection highlight
 * colour). The whole overlay is off by default and can only be switched on
 * from the in-game port menu. Controls use normalized centres (landscape), dp
 * diameters and 0..1 opacity.
 *
 * The revised set shared with TH10: Z (Shot), B (Bomb), Shift (Focus), one
 * joystick (replacing the four separate arrow buttons), Enter (Confirm) and
 * Skip dialogue. Pause/Back is not a touch button: the fixed round Esc does
 * that and is neither movable nor editable.
 *
 * ACTION_MASKS keeps the TH15 bit layout so the two ports stay comparable; for
 * TH10 the bits are translated to the game's virtual keys in AndroidMain.cpp
 * (Shot=Z, Bomb=X, Focus=Shift, Pause=Esc, arrows, Confirm=Enter, Skip=Ctrl).
 * The joystick has mask 0 and produces the four direction bits from its drag.
 */
final class TouchButtons {
    static final int COUNT = 6;
    static final int SHOT = 0;
    static final int BOMB = 1;
    static final int FOCUS = 2;
    static final int JOYSTICK = 3;
    static final int CONFIRM = 4;
    static final int SKIP = 5;
    static final int[] ACTION_MASKS = {
            0x00001, // Shot    -> Z
            0x00002, // Bomb    -> X
            0x00008, // Focus   -> Shift
            0x00000, // Joystick: Up/Down/Left/Right from the drag offset
            0x80000, // Confirm -> Enter
            0x00200  // Skip    -> Ctrl
    };
    // Up, Down, Left, Right (same bits as TH15's arrow buttons).
    static final int[] JOYSTICK_BITS = {0x00010, 0x00020, 0x00040, 0x00080};
    // Label shown on each drawn control (the joystick is drawn without text).
    static final int[] LABEL_RES = {
            R.string.touch_ctl_shot, R.string.touch_ctl_bomb, R.string.touch_ctl_focus,
            0, R.string.touch_ctl_confirm, R.string.touch_ctl_skip
    };
    static final float MIN_DIAMETER_DP = 40f, MAX_DIAMETER_DP = 132f;
    static final float SIZE_STEP_DP = 8f;
    static final float MIN_OPACITY = 0.20f, OPACITY_STEP = 0.10f;
    // Shot/Bomb/Focus on the right as in TH15; the joystick takes the
    // bottom-left where TH15's arrow buttons used to be, and is visible by
    // default (the four arrow ghosts were not).
    private static final float[] DEFAULT_X = {0.86f, 0.735f, 0.645f, 0.16f, 0.50f, 0.38f};
    private static final float[] DEFAULT_Y = {0.71f, 0.83f, 0.85f, 0.70f, 0.35f, 0.35f};
    private static final float[] DEFAULT_DIAMETER = {86f, 72f, 72f, 112f, 64f, 58f};
    private static final boolean[] DEFAULT_VISIBLE = {true, true, true, true, false, false};
    private static final float DEFAULT_OPACITY = 0.70f;
    private static final String PREFS = "port";
    private static final String KEY_ENABLED = "touch_buttons";
    private static final String KEY_LAYOUT = "touch_button_layout";

    static final class Control {
        float x, y, diameterDp, opacity;
        boolean visible;
    }

    private final SharedPreferences prefs;
    private final Control[] controls = new Control[COUNT];
    private boolean enabled;

    TouchButtons(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        for (int i = 0; i < COUNT; i++) controls[i] = new Control();
        reload();
    }

    private static float clamp(float value, float low, float high) {
        return Math.max(low, Math.min(high, value));
    }

    private static void defaultControl(Control c, int index) {
        c.x = DEFAULT_X[index];
        c.y = DEFAULT_Y[index];
        c.diameterDp = DEFAULT_DIAMETER[index];
        c.opacity = DEFAULT_OPACITY;
        c.visible = DEFAULT_VISIBLE[index];
    }

    void reload() {
        enabled = prefs.getBoolean(KEY_ENABLED, false);
        for (int i = 0; i < COUNT; i++) defaultControl(controls[i], i);
        String raw = prefs.getString(KEY_LAYOUT, "");
        if (raw == null || raw.isEmpty()) return;
        String[] rows = raw.split(";", -1);
        if (rows.length != COUNT) return;
        Control[] parsed = new Control[COUNT];
        try {
            for (int i = 0; i < COUNT; i++) {
                String[] f = rows[i].split(",", -1);
                if (f.length != 5) return;
                Control c = new Control();
                c.x = clamp(Float.parseFloat(f[0]), 0f, 1f);
                c.y = clamp(Float.parseFloat(f[1]), 0f, 1f);
                c.diameterDp = clamp(Float.parseFloat(f[2]), MIN_DIAMETER_DP, MAX_DIAMETER_DP);
                c.opacity = clamp(Float.parseFloat(f[3]), MIN_OPACITY, 1f);
                if (!f[4].equals("0") && !f[4].equals("1")) return;
                c.visible = f[4].equals("1");
                parsed[i] = c;
            }
        } catch (NumberFormatException ignored) {
            return;
        }
        System.arraycopy(parsed, 0, controls, 0, COUNT);
    }

    void save() {
        StringBuilder raw = new StringBuilder();
        for (int i = 0; i < COUNT; i++) {
            Control c = controls[i];
            if (i > 0) raw.append(';');
            raw.append(Float.toString(c.x)).append(',')
                    .append(Float.toString(c.y)).append(',')
                    .append(Float.toString(c.diameterDp)).append(',')
                    .append(Float.toString(c.opacity)).append(',')
                    .append(c.visible ? '1' : '0');
        }
        prefs.edit().putBoolean(KEY_ENABLED, enabled).putString(KEY_LAYOUT, raw.toString()).apply();
    }

    boolean isEnabled() { return enabled; }
    void setEnabled(boolean value) { enabled = value; }
    Control control(int index) { return controls[index]; }

    void resetLayout() {
        for (int i = 0; i < COUNT; i++) defaultControl(controls[i], i);
    }

    void toggleVisible(int index) { controls[index].visible = !controls[index].visible; }

    void moveBy(int index, float dx, float dy, float density, int width, int height) {
        if (width <= 0 || height <= 0) return;
        Control c = controls[index];
        float rx = c.diameterDp * density * 0.5f;
        float ry = rx;
        c.x = (clamp(c.x * width + dx, Math.min(rx, width * 0.5f), Math.max(width - rx, width * 0.5f))) / width;
        c.y = (clamp(c.y * height + dy, Math.min(ry, height * 0.5f), Math.max(height - ry, height * 0.5f))) / height;
    }

    void resizeBy(int index, float deltaDp, float density, int width, int height) {
        Control c = controls[index];
        c.diameterDp = clamp(c.diameterDp + deltaDp, MIN_DIAMETER_DP, MAX_DIAMETER_DP);
        moveBy(index, 0f, 0f, density, width, height);
    }

    void opacityBy(int index, float delta) {
        Control c = controls[index];
        c.opacity = clamp(c.opacity + delta, MIN_OPACITY, 1f);
    }
}
