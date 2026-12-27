package com.zun.th07;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.libsdl.app.SDLActivity;

import java.util.Locale;

/**
 * The game surface: SDLActivity + a small round Esc overlay.
 *
 * TH10-style: the button sits in the top corner of the dominant hand
 * (right-handed: top-left, left-handed: top-right) and sends Escape, which
 * pauses during play and goes back in menus. Four fingers still work.
 *
 * Since v1.2.0 a long press (600 ms, as in the TH08 port) on that button, or on
 * a physical Esc key, opens the port menu over a held game. The menu can remap
 * physical keyboard / controller buttons; the game sees the original keycodes.
 */
public class PerfectCherryBlossom extends SDLActivity {
    private static final String PREFS = "port";
    private static final String KEY_LEFT_HANDED = "left_handed";
    private static final String KEY_UI_LANGUAGE = "ui_language";
    private static final long PORT_MENU_HOLD_MS = 600;

    private static native void nativeSetPortMenu(boolean open);

    private Button escButton;
    private Handler handler;

    // Long-press detection for the round button and for a physical Esc key.
    private Runnable escButtonHoldRunnable;
    private Runnable escKeyHoldRunnable;
    private boolean escButtonHeld;
    private boolean escButtonLongPressed;
    private boolean escKeyHeld;
    private boolean escKeyMenuOpened;

    // Port menu overlay (views added on top of SDLActivity's mLayout).
    private PortKeyMap keyMap;
    private FrameLayout portMenuOverlay;
    private boolean portMenuOpen;
    private boolean keysScreen;
    private int capturingAction = -1;
    private TextView portKeysStatus;
    private Button[] keyButtons;

    @Override
    protected void attachBaseContext(Context base) {
        // Follow the launcher's UI language ("Language" on the start screen).
        String code = base.getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString(KEY_UI_LANGUAGE, "system");
        if (code == null || code.isEmpty() || code.equals("system")) {
            super.attachBaseContext(base);
            return;
        }
        Locale locale = new Locale(code);
        Locale.setDefault(locale);
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocale(locale);
        super.attachBaseContext(base.createConfigurationContext(configuration));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        handler = new Handler(Looper.getMainLooper());
        keyMap = new PortKeyMap(this);
        escButtonHoldRunnable = () -> {
            if (escButtonHeld && !portMenuOpen) {
                escButtonLongPressed = true;
                openPortMenu();
            }
        };
        escKeyHoldRunnable = () -> {
            if (escKeyHeld && !portMenuOpen) {
                escKeyMenuOpened = true;
                openPortMenu();
            }
        };
        addEscOverlay();
    }

    @Override
    protected void onResume() {
        super.onResume();
        placeEscOverlay();
    }

    @Override
    protected void onPause() {
        cancelEscTimers();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        cancelEscTimers();
        if (portMenuOpen) {
            portMenuOpen = false;
            try {
                nativeSetPortMenu(false);
            } catch (Throwable ignored) {
            }
        }
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) {
            cancelEscTimers();
        }
    }

    private void cancelEscTimers() {
        if (handler != null) {
            if (escButtonHoldRunnable != null) handler.removeCallbacks(escButtonHoldRunnable);
            if (escKeyHoldRunnable != null) handler.removeCallbacks(escKeyHoldRunnable);
        }
        escButtonHeld = false;
        escButtonLongPressed = false;
        escKeyHeld = false;
        escKeyMenuOpened = false;
    }

    private boolean isLeftHanded() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        return prefs.getBoolean(KEY_LEFT_HANDED, false);
    }

    private void addEscOverlay() {
        if (mLayout == null) {
            return;
        }
        escButton = new Button(this);
        escButton.setText("Esc");
        escButton.setAllCaps(false);
        escButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        escButton.setTextColor(0xE6FFFFFF);
        escButton.setGravity(Gravity.CENTER);
        escButton.setPadding(0, 0, 0, 0);
        escButton.setMinWidth(0);
        escButton.setMinimumWidth(0);
        escButton.setMinHeight(0);
        escButton.setMinimumHeight(0);
        escButton.setAlpha(0.65f);

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0x40000000);
        circle.setStroke(Math.max(1, dp(2)), 0xCCFFFFFF);
        escButton.setBackground(circle);

        escButton.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                v.setPressed(true);
                escButtonHeld = true;
                escButtonLongPressed = false;
                handler.removeCallbacks(escButtonHoldRunnable);
                handler.postDelayed(escButtonHoldRunnable, PORT_MENU_HOLD_MS);
                return true;
            case MotionEvent.ACTION_UP:
                v.setPressed(false);
                handler.removeCallbacks(escButtonHoldRunnable);
                escButtonHeld = false;
                if (!escButtonLongPressed) {
                    tapEsc();
                }
                escButtonLongPressed = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                v.setPressed(false);
                handler.removeCallbacks(escButtonHoldRunnable);
                escButtonHeld = false;
                escButtonLongPressed = false;
                return true;
            default:
                return true;
            }
        });
        mLayout.addView(escButton, overlayParams());
        escButton.bringToFront();
    }

    private void placeEscOverlay() {
        if (escButton == null) {
            return;
        }
        escButton.setLayoutParams(overlayParams());
        if (portMenuOpen) {
            escButton.setVisibility(View.GONE);
            if (portMenuOverlay != null) portMenuOverlay.bringToFront();
        } else {
            escButton.setVisibility(View.VISIBLE);
            escButton.bringToFront();
        }
    }

    private RelativeLayout.LayoutParams overlayParams() {
        int size = dp(52);
        int margin = dp(8);
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(size, size);
        params.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        params.addRule(isLeftHanded()
            ? RelativeLayout.ALIGN_PARENT_RIGHT : RelativeLayout.ALIGN_PARENT_LEFT);
        params.setMargins(margin, margin, margin, margin);
        return params;
    }

    /** Short tap / short press: the usual game Escape pulse. */
    private void tapEsc() {
        try {
            onNativeKeyDown(KeyEvent.KEYCODE_ESCAPE);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    onNativeKeyUp(KeyEvent.KEYCODE_ESCAPE);
                } catch (Throwable ignored) {
                }
            }, 90);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------ key events

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        final int keyCode = event.getKeyCode();
        final int action = event.getAction();

        if (portMenuOpen) {
            if (capturingAction >= 0) {
                if (keyCode == KeyEvent.KEYCODE_BACK) {
                    if (action == KeyEvent.ACTION_DOWN) handlePortMenuBack();
                    return true;
                }
                if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    onCapturedKey(keyCode);
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) {
                return super.dispatchKeyEvent(event);
            }
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                && (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE)) {
                handlePortMenuBack();
            }
            return true;
        }

        // In play: short Esc = pause (sent on release), long Esc = port menu.
        if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    escKeyHeld = true;
                    escKeyMenuOpened = false;
                    handler.removeCallbacks(escKeyHoldRunnable);
                    handler.postDelayed(escKeyHoldRunnable, PORT_MENU_HOLD_MS);
                }
            } else if (action == KeyEvent.ACTION_UP) {
                handler.removeCallbacks(escKeyHoldRunnable);
                boolean opened = escKeyMenuOpened;
                escKeyHeld = false;
                escKeyMenuOpened = false;
                if (!opened) tapEsc();
            }
            return true;
        }

        // Physical key remapping: feed SDL the action's canonical keycode.
        int canonical = keyMap.canonicalForKey(keyCode);
        if (canonical != 0 && canonical != keyCode) {
            KeyEvent mapped = new KeyEvent(event.getDownTime(), event.getEventTime(), action,
                canonical, event.getRepeatCount(), event.getMetaState(), event.getDeviceId(),
                event.getScanCode(), event.getFlags(), event.getSource());
            return super.dispatchKeyEvent(mapped);
        }
        if (canonical == 0 && keyMap.isReplacedDefault(keyCode)) {
            // The action was rebound: its old default must not reach SDL.
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (portMenuOpen) {
            handlePortMenuBack();
            return;
        }
        super.onBackPressed();
    }

    private void onCapturedKey(int keyCode) {
        if (capturingAction < 0) {
            return;
        }
        if (!PortKeyMap.isBindable(keyCode)) {
            if (portKeysStatus != null) portKeysStatus.setText(R.string.port_keys_waiting);
            return;
        }
        int action = capturingAction;
        int conflict = keyMap.bind(action, keyCode);
        if (conflict >= 0) {
            if (portKeysStatus != null) {
                portKeysStatus.setText(getString(R.string.port_keys_duplicate,
                    getString(PortKeyMap.LABEL_RES[conflict])));
            }
            return;
        }
        capturingAction = -1;
        if (portKeysStatus != null) portKeysStatus.setText("");
        refreshKeyButtons();
    }

    // ------------------------------------------------------------ port menu

    private void openPortMenu() {
        if (portMenuOpen || mLayout == null) {
            return;
        }
        portMenuOpen = true;
        keysScreen = false;
        capturingAction = -1;
        if (escButton != null) escButton.setVisibility(View.GONE);

        portMenuOverlay = new FrameLayout(this);
        portMenuOverlay.setBackgroundColor(0x99000000);
        portMenuOverlay.setClickable(true);
        mLayout.addView(portMenuOverlay, new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        portMenuOverlay.bringToFront();
        showPortMenuMain();
        try {
            nativeSetPortMenu(true);
        } catch (Throwable ignored) {
        }
    }

    private void closePortMenu() {
        if (!portMenuOpen) {
            return;
        }
        capturingAction = -1;
        keysScreen = false;
        if (portMenuOverlay != null && mLayout != null) {
            mLayout.removeView(portMenuOverlay);
        }
        portMenuOverlay = null;
        portKeysStatus = null;
        keyButtons = null;
        if (escButton != null) {
            escButton.setVisibility(View.VISIBLE);
            escButton.bringToFront();
        }
        portMenuOpen = false;
        try {
            nativeSetPortMenu(false);
        } catch (Throwable ignored) {
        }
    }

    private void handlePortMenuBack() {
        if (capturingAction >= 0) {
            capturingAction = -1;
            if (portKeysStatus != null) portKeysStatus.setText("");
            refreshKeyButtons();
            return;
        }
        if (keysScreen) {
            showPortMenuMain();
            return;
        }
        closePortMenu();
    }

    private void showPortMenuMain() {
        keysScreen = false;
        capturingAction = -1;
        portKeysStatus = null;
        keyButtons = null;
        if (portMenuOverlay == null) {
            return;
        }
        portMenuOverlay.removeAllViews();

        LinearLayout content = newPanelContent();
        content.addView(makeTitle(getString(R.string.port_menu_title), 22));
        content.addView(makeHint(getString(R.string.port_menu_paused)));
        content.addView(spacer(dp(12)));

        Button resume = makeButton(getString(R.string.port_menu_resume), true);
        resume.setOnClickListener(v -> closePortMenu());
        content.addView(resume);
        content.addView(spacer(dp(4)));

        Button keys = makeButton(getString(R.string.port_menu_keys), false);
        keys.setOnClickListener(v -> showPortKeysScreen());
        content.addView(keys);
        content.addView(spacer(dp(12)));

        content.addView(makeHint(getString(R.string.port_menu_hint)));
        content.addView(spacer(dp(4)));
        content.addView(makeHint(getString(R.string.port_menu_version, versionName())));
        addPortMenuPanel(content);
    }

    private void showPortKeysScreen() {
        keysScreen = true;
        capturingAction = -1;
        if (portMenuOverlay == null) {
            return;
        }
        portMenuOverlay.removeAllViews();

        LinearLayout content = newPanelContent();
        content.addView(makeTitle(getString(R.string.port_keys_title), 20));
        content.addView(makeHint(getString(R.string.port_keys_hint)));
        content.addView(spacer(dp(6)));

        portKeysStatus = makeHint("");
        portKeysStatus.setTextColor(0xFFFFD27A);
        content.addView(portKeysStatus);
        content.addView(spacer(dp(4)));

        keyButtons = new Button[PortKeyMap.COUNT];
        for (int i = 0; i < PortKeyMap.COUNT; i++) {
            final int action = i;
            Button row = makeButton("", false);
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            row.setOnClickListener(v -> startCapture(action));
            keyButtons[i] = row;
            content.addView(row);
        }
        refreshKeyButtons();

        content.addView(spacer(dp(4)));
        Button reset = makeButton(getString(R.string.port_keys_reset), false);
        reset.setOnClickListener(v -> {
            keyMap.resetDefaults();
            capturingAction = -1;
            if (portKeysStatus != null) portKeysStatus.setText("");
            refreshKeyButtons();
        });
        content.addView(reset);

        Button back = makeButton(getString(R.string.port_keys_back), true);
        back.setOnClickListener(v -> {
            capturingAction = -1;
            showPortMenuMain();
        });
        content.addView(back);
        addPortMenuPanel(content);
    }

    private void startCapture(int action) {
        capturingAction = action;
        if (portKeysStatus != null) {
            portKeysStatus.setText(R.string.port_keys_waiting);
        }
        refreshKeyButtons();
    }

    private void refreshKeyButtons() {
        if (keyButtons == null) {
            return;
        }
        for (int i = 0; i < PortKeyMap.COUNT; i++) {
            if (keyButtons[i] == null) continue;
            String actionName = getString(PortKeyMap.LABEL_RES[i]);
            String value = i == capturingAction
                ? getString(R.string.port_keys_waiting)
                : PortKeyMap.keyLabel(keyMap.keyFor(i));
            keyButtons[i].setText(getString(R.string.port_keys_row, actionName, value));
        }
    }

    // ------------------------------------------------------------ UI helpers

    private void addPortMenuPanel(LinearLayout content) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            dp(360), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        params.setMargins(dp(12), dp(14), dp(12), dp(14));
        portMenuOverlay.addView(scroll, params);
    }

    private LinearLayout newPanelContent() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(20), dp(16), dp(20), dp(16));
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setCornerRadius(dp(18));
        background.setColor(0xF0181820);
        background.setStroke(Math.max(1, dp(1)), 0x55FFFFFF);
        content.setBackground(background);
        return content;
    }

    private TextView makeTitle(String text, float sizeSp) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(0xFFFFFFFF);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(4), dp(4), dp(4), dp(4));
        return view;
    }

    private TextView makeHint(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        view.setTextColor(0xFFB8B8C4);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(4), dp(3), dp(4), dp(3));
        return view;
    }

    private View spacer(int heightPx) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, heightPx));
        return view;
    }

    private Button makeButton(String text, boolean primary) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        button.setTextColor(primary ? 0xFF1B1117 : 0xFFFFFFFF);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(6), dp(12), dp(6));
        button.setMinHeight(dp(42));
        button.setMinimumHeight(dp(42));
        button.setMinWidth(0);
        button.setMinimumWidth(0);

        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setCornerRadius(dp(12));
        background.setColor(primary ? 0xFFE08AA8 : 0xFF3A3A46);
        if (!primary) {
            background.setStroke(Math.max(1, dp(1)), 0x33FFFFFF);
        }
        button.setBackground(background);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(3), 0, dp(3));
        button.setLayoutParams(params);
        return button;
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
