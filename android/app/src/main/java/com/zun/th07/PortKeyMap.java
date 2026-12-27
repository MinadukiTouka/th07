package com.zun.th07;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;

/**
 * Physical keyboard / controller button remapping edited in the in-game port menu.
 *
 * The game itself still sees the original keycodes: PerfectCherryBlossom's
 * dispatchKeyEvent translates a bound physical key to the action's canonical
 * keycode before SDL sees it. Bindings live in the same "port" prefs as the
 * launcher settings (key_<action> = Android KeyEvent keyCode).
 */
final class PortKeyMap {
    static final int SHOOT = 0;
    static final int BOMB = 1;
    static final int FOCUS = 2;
    static final int MENU = 3;
    static final int SKIP = 4;
    static final int UP = 5;
    static final int DOWN = 6;
    static final int LEFT = 7;
    static final int RIGHT = 8;
    static final int COUNT = 9;

    private static final String PREFS = "port";
    private static final String PREFIX = "key_";

    private static final String[] ACTIONS = {
        "shoot", "bomb", "focus", "menu", "skip", "up", "down", "left", "right"
    };

    // Defaults match Controller::GetInput() before remapping: Z shoot, X bomb,
    // Shift focus, Esc pause, Ctrl skip, arrow keys move.
    static final int[] DEFAULTS = {
        KeyEvent.KEYCODE_Z,
        KeyEvent.KEYCODE_X,
        KeyEvent.KEYCODE_SHIFT_LEFT,
        KeyEvent.KEYCODE_ESCAPE,
        KeyEvent.KEYCODE_CTRL_LEFT,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT
    };

    // What SDL/TH07 receives when a bound physical key is pressed.
    static final int[] CANONICAL = DEFAULTS.clone();

    // Every physical default Controller::GetInput() accepts for an action. Once
    // an action is rebound, its old defaults are swallowed in dispatchKeyEvent
    // so the original key stops acting (a freed key can be given to another
    // action). Esc (MENU) stays the special pause / port-menu gesture.
    private static final int[][] NATIVE_DEFAULTS = {
        {KeyEvent.KEYCODE_Z},
        {KeyEvent.KEYCODE_X},
        {KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT},
        {KeyEvent.KEYCODE_ESCAPE},
        {KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT},
        {KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_NUMPAD_8},
        {KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_NUMPAD_2},
        {KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_NUMPAD_4},
        {KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_NUMPAD_6}
    };

    static final int[] LABEL_RES = {
        R.string.port_key_shoot,
        R.string.port_key_bomb,
        R.string.port_key_focus,
        R.string.port_key_menu,
        R.string.port_key_skip,
        R.string.port_key_up,
        R.string.port_key_down,
        R.string.port_key_left,
        R.string.port_key_right
    };

    private final SharedPreferences prefs;
    private final int[] keys = new int[COUNT];

    PortKeyMap(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        for (int i = 0; i < COUNT; i++) {
            keys[i] = prefs.getInt(PREFIX + ACTIONS[i], DEFAULTS[i]);
        }
    }

    int keyFor(int action) {
        return keys[action];
    }

    int actionForKey(int keyCode) {
        for (int i = 0; i < COUNT; i++) {
            if (keys[i] == keyCode) {
                return i;
            }
        }
        return -1;
    }

    /** Canonical keycode SDL should receive for this physical key, or 0 if unbound. */
    int canonicalForKey(int keyCode) {
        int action = actionForKey(keyCode);
        return action < 0 ? 0 : CANONICAL[action];
    }

    /** True when this key is an old native default of an action that was rebound. */
    boolean isReplacedDefault(int keyCode) {
        for (int action = 0; action < COUNT; action++) {
            if (action == MENU || keys[action] == DEFAULTS[action]) {
                continue;
            }
            for (int old : NATIVE_DEFAULTS[action]) {
                if (old == keyCode) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Returns -1 on success, otherwise the action already using this key. */
    int bind(int action, int keyCode) {
        // Esc stays the pause / long-press-port-menu gesture; it cannot be
        // taken over by another action (Pause itself may still move elsewhere).
        if (action != MENU && keyCode == KeyEvent.KEYCODE_ESCAPE) {
            return MENU;
        }
        for (int i = 0; i < COUNT; i++) {
            if (i != action && keys[i] == keyCode) {
                return i;
            }
        }
        keys[action] = keyCode;
        prefs.edit().putInt(PREFIX + ACTIONS[action], keyCode).apply();
        return -1;
    }

    void resetDefaults() {
        SharedPreferences.Editor editor = prefs.edit();
        for (int i = 0; i < COUNT; i++) {
            keys[i] = DEFAULTS[i];
            editor.putInt(PREFIX + ACTIONS[i], DEFAULTS[i]);
        }
        editor.apply();
    }

    /** Keys that cannot be used as game bindings (system/navigation keys). */
    static boolean isBindable(int keyCode) {
        switch (keyCode) {
        case KeyEvent.KEYCODE_BACK:
        case KeyEvent.KEYCODE_HOME:
        case KeyEvent.KEYCODE_POWER:
        case KeyEvent.KEYCODE_VOLUME_UP:
        case KeyEvent.KEYCODE_VOLUME_DOWN:
        case KeyEvent.KEYCODE_VOLUME_MUTE:
            return false;
        default:
            return keyCode > 0;
        }
    }

    static String keyLabel(int keyCode) {
        switch (keyCode) {
        case KeyEvent.KEYCODE_DPAD_UP:
            return "↑";
        case KeyEvent.KEYCODE_DPAD_DOWN:
            return "↓";
        case KeyEvent.KEYCODE_DPAD_LEFT:
            return "←";
        case KeyEvent.KEYCODE_DPAD_RIGHT:
            return "→";
        case KeyEvent.KEYCODE_BUTTON_A:
            return "Pad A";
        case KeyEvent.KEYCODE_BUTTON_B:
            return "Pad B";
        case KeyEvent.KEYCODE_BUTTON_X:
            return "Pad X";
        case KeyEvent.KEYCODE_BUTTON_Y:
            return "Pad Y";
        case KeyEvent.KEYCODE_BUTTON_L1:
            return "Pad L1";
        case KeyEvent.KEYCODE_BUTTON_R1:
            return "Pad R1";
        case KeyEvent.KEYCODE_BUTTON_L2:
            return "Pad L2";
        case KeyEvent.KEYCODE_BUTTON_R2:
            return "Pad R2";
        case KeyEvent.KEYCODE_BUTTON_START:
            return "Pad Start";
        case KeyEvent.KEYCODE_BUTTON_SELECT:
            return "Pad Select";
        default:
            break;
        }
        String name = KeyEvent.keyCodeToString(keyCode);
        if (name == null) {
            return String.valueOf(keyCode);
        }
        if (name.startsWith("KEYCODE_")) {
            name = name.substring("KEYCODE_".length());
        }
        return name;
    }
}
