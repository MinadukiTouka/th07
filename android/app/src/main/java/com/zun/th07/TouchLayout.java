package com.zun.th07;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Layout of the optional on-screen touch buttons (TH08-style touch overlay).
 * Only the four action buttons are customizable: Shot (label "Z", sends Z),
 * Bomb (label "B", sends X), Focus (label "Shift", sends Shift) and Skip
 * (sends Ctrl). Pause and the port menu always use the fixed corner Esc / ≡
 * pair, which is not part of this overlay and cannot be moved or customized.
 *
 * Everything is stored in the port prefs. The overlay itself is OFF by default
 * and can only be switched on from the in-game port menu; see
 * PerfectCherryBlossom.KEY_TOUCH_BUTTONS.
 *
 * x / y are the button centre as a fraction of the full screen; size is the
 * circle diameter in dp; opacity is 0.15..1.0.
 */
final class TouchLayout {
    static final int SHOT = 0;
    static final int BOMB = 1;
    static final int FOCUS = 2;
    static final int SKIP = 3;
    static final int COUNT = 4;

    private static final String PREFIX = "touch_btn_";
    private static final String[] NAMES = {"shot", "bomb", "focus", "skip"};

    static final int[] LABEL_RES = {
        R.string.touch_ctl_shot,
        R.string.touch_ctl_bomb,
        R.string.touch_ctl_focus,
        R.string.touch_ctl_skip
    };

    // TH08-like default positions (fractions of the window). Right-handed
    // layout: action buttons in the right black bar / right edge. For
    // left-handed players the defaults are mirrored. Pause/menu live on the
    // fixed corner Esc / ≡ pair.
    private static final float[] DEFAULT_X = {0.86f, 0.93f, 0.78f, 0.93f};
    private static final float[] DEFAULT_Y = {0.76f, 0.55f, 0.88f, 0.20f};
    private static final int[] DEFAULT_SIZE_DP = {64, 52, 56, 44};

    static final float DEFAULT_OPACITY = 0.55f;
    static final float MIN_OPACITY = 0.15f;
    static final float MAX_OPACITY = 1.0f;
    static final int MIN_SIZE_DP = 32;
    static final int MAX_SIZE_DP = 120;

    final float[] x = new float[COUNT];
    final float[] y = new float[COUNT];
    final int[] sizeDp = new int[COUNT];
    final float[] opacity = new float[COUNT];
    final boolean[] visible = new boolean[COUNT];

    private final SharedPreferences prefs;
    private final boolean leftHanded;

    TouchLayout(Context context, boolean leftHanded) {
        this.leftHanded = leftHanded;
        prefs = context.getSharedPreferences("port", Context.MODE_PRIVATE);
        for (int i = 0; i < COUNT; i++) {
            x[i] = clamp01(prefs.getFloat(PREFIX + NAMES[i] + "_x", defaultX(i)));
            y[i] = clamp01(prefs.getFloat(PREFIX + NAMES[i] + "_y", DEFAULT_Y[i]));
            sizeDp[i] = clampSize(prefs.getInt(PREFIX + NAMES[i] + "_size", DEFAULT_SIZE_DP[i]));
            opacity[i] = clampOpacity(
                prefs.getFloat(PREFIX + NAMES[i] + "_opacity", DEFAULT_OPACITY));
            visible[i] = prefs.getBoolean(PREFIX + NAMES[i] + "_visible", true);
        }
    }

    private float defaultX(int index) {
        return leftHanded ? 1.0f - DEFAULT_X[index] : DEFAULT_X[index];
    }

    void save() {
        SharedPreferences.Editor editor = prefs.edit();
        for (int i = 0; i < COUNT; i++) {
            String prefix = PREFIX + NAMES[i] + "_";
            editor.putFloat(prefix + "x", x[i]);
            editor.putFloat(prefix + "y", y[i]);
            editor.putInt(prefix + "size", sizeDp[i]);
            editor.putFloat(prefix + "opacity", opacity[i]);
            editor.putBoolean(prefix + "visible", visible[i]);
        }
        editor.apply();
    }

    void resetDefaults() {
        for (int i = 0; i < COUNT; i++) {
            x[i] = defaultX(i);
            y[i] = DEFAULT_Y[i];
            sizeDp[i] = DEFAULT_SIZE_DP[i];
            opacity[i] = DEFAULT_OPACITY;
            visible[i] = true;
        }
        save();
    }

    static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    static float clampOpacity(float value) {
        return Math.max(MIN_OPACITY, Math.min(MAX_OPACITY, value));
    }

    static int clampSize(int value) {
        return Math.max(MIN_SIZE_DP, Math.min(MAX_SIZE_DP, value));
    }
}
