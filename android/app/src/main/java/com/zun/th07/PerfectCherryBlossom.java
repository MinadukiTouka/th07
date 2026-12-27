package com.zun.th07;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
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
 * a physical Esc key, opens the port menu over a held game. Besides Resume, the
 * menu can switch on TH08-style on-screen touch buttons (off by default) and
 * edit their layout (drag to move, size, opacity, show/hide, reset).
 */
public class PerfectCherryBlossom extends SDLActivity implements TouchControlsView.Host {
    private static final String PREFS = "port";
    private static final String KEY_LEFT_HANDED = "left_handed";
    private static final String KEY_UI_LANGUAGE = "ui_language";
    private static final String KEY_TOUCH_BUTTONS = "touch_buttons";
    private static native void nativeSetPortMenu(boolean open);
    private static native void nativeSetTouchButtons(boolean enabled);

    private Button escButton;
    private Button escMenuButton;
    private LinearLayout escOverlay;
    private Handler handler;

    // Port menu overlay (views added on top of SDLActivity's mLayout).
    private FrameLayout portMenuOverlay;
    private boolean portMenuOpen;
    private boolean touchScreen;

    // Optional TH08-style on-screen touch buttons.
    private TouchLayout touchLayout;
    private TouchControlsView touchControls;
    private boolean touchButtonsEnabled;
    private boolean editingTouch;
    private LinearLayout touchEditorBar;
    private TextView touchEditSelection;
    private Button touchEditHideButton;

    // Additional v1.2.0 feature: physical keyboard / controller button remap.
    private PortKeyMap keyMap;
    private int capturingAction = -1;
    private boolean physicalScreen;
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
        touchLayout = new TouchLayout(this, isLeftHanded());
        touchButtonsEnabled = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getBoolean(KEY_TOUCH_BUTTONS, false);
        keyMap = new PortKeyMap(this);
        addEscOverlay();
        if (touchButtonsEnabled) {
            syncTouchControls();
        }
        requestDisplayRefreshRate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        placeEscOverlay();
        try {
            nativeSetTouchButtons(touchButtonsEnabled);
        } catch (Throwable ignored) {
        }
        requestDisplayRefreshRate();
    }

    @Override
    protected void onPause() {
        if (touchControls != null) {
            touchControls.cancelPending();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (touchControls != null) {
            touchControls.cancelPending();
        }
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
            if (touchControls != null) {
                touchControls.cancelPending();
            }
        }
    }

    private boolean isLeftHanded() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        return prefs.getBoolean(KEY_LEFT_HANDED, false);
    }

    // ----------------------------------- Esc + menu corner (TH15 lookup/style)

    private void addEscOverlay() {
        if (mLayout == null) {
            return;
        }
        // TH15's horizontal pair, same order: thin ≡ menu key on the left,
        // round outlined "Esc" on its right. The pair is aligned to the
        // dominant-hand corner (right-handed: top-left, left-handed: top-right).
        escOverlay = new LinearLayout(this);
        escOverlay.setOrientation(LinearLayout.HORIZONTAL);

        escMenuButton = makeCornerMenuButton();
        escButton = makeCornerEscButton();
        escMenuButton.setOnClickListener(v -> {
            if (!portMenuOpen) {
                openPortMenu();
            }
        });
        escButton.setOnClickListener(v -> {
            if (!portMenuOpen) {
                tapEsc();
            }
        });
        escOverlay.addView(escMenuButton);
        escOverlay.addView(escButton);

        mLayout.addView(escOverlay, overlayParams());
        updateEscVisibility();
    }

    /** TH15's thin ≡ menu button: transparent, 44x40 dp, 16 sp, alpha 0.55. */
    private Button makeCornerMenuButton() {
        Button b = new Button(this);
        b.setText("\u2261");
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        b.setTextColor(0xCCFFFFFF);
        b.setBackgroundColor(0x00000000);
        b.setAlpha(0.55f);
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(40));
        lp.rightMargin = dp(2);
        b.setLayoutParams(lp);
        return b;
    }

    /** TH15's round outlined Esc: 56 dp, 12 sp, 0x40000000 fill, 2 dp rim. */
    private Button makeCornerEscButton() {
        Button b = new Button(this);
        b.setText("Esc");
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setTextColor(0xE6FFFFFF);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0x40000000);
        circle.setStroke(Math.max(1, dp(2)), 0xCCFFFFFF);
        b.setBackground(circle);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setGravity(Gravity.CENTER);
        int size = dp(56);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.leftMargin = dp(4);
        b.setLayoutParams(lp);
        return b;
    }

    private void placeEscOverlay() {
        if (escOverlay == null) {
            return;
        }
        escOverlay.setLayoutParams(overlayParams());
        if (!portMenuOpen && touchControls != null && touchButtonsEnabled) {
            touchControls.bringToFront();
        }
        updateEscVisibility();
        if (portMenuOpen && portMenuOverlay != null) {
            portMenuOverlay.bringToFront();
        }
    }

    private void updateEscVisibility() {
        if (escOverlay == null) {
            return;
        }
        boolean visible = !portMenuOpen;
        escOverlay.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            escOverlay.bringToFront();
        }
    }

    private RelativeLayout.LayoutParams overlayParams() {
        // TH15: margin 6 dp, wrap_content pair, aligned to the same side as the
        // handedness setting (right-handed left / left-handed right).
        int margin = dp(6);
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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

    // ------------------------------------------------------- touch buttons

    private void setTouchButtonsEnabled(boolean enabled) {
        if (touchButtonsEnabled == enabled) {
            return;
        }
        touchButtonsEnabled = enabled;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_TOUCH_BUTTONS, enabled).apply();
        try {
            // The on-screen buttons and the TH10 gesture system are mutually
            // exclusive: enabling the buttons switches gestures off natively.
            nativeSetTouchButtons(enabled);
        } catch (Throwable ignored) {
        }
        syncTouchControls();
    }

    /** Create or remove the optional on-screen touch buttons. */
    private void syncTouchControls() {
        if (mLayout == null) {
            return;
        }
        if (touchButtonsEnabled) {
            if (touchControls == null) {
                touchControls = new TouchControlsView(this, touchLayout, this);
                mLayout.addView(touchControls, new RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            if (portMenuOpen && !editingTouch) {
                // Hiding the view mid-touch may not deliver ACTION_CANCEL, so
                // release any held virtual keys explicitly before the menu.
                touchControls.cancelPending();
            }
            touchControls.setVisibility(portMenuOpen && !editingTouch ? View.GONE : View.VISIBLE);
            touchControls.bringToFront();
        } else {
            if (touchControls != null) {
                mLayout.removeView(touchControls);
                touchControls = null;
            }
        }
        updateEscVisibility();
        if (portMenuOpen && portMenuOverlay != null && !editingTouch) {
            portMenuOverlay.bringToFront();
        }
        if (editingTouch && touchEditorBar != null) {
            touchEditorBar.bringToFront();
        }
    }

    // TouchControlsView.Host: the buttons stand in for physical keys.

    @Override
    public void touchKeyDown(int keyCode) {
        try {
            onNativeKeyDown(keyCode);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void touchKeyUp(int keyCode) {
        try {
            onNativeKeyUp(keyCode);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void touchSelectionChanged() {
        updateTouchEditorLabel();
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
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                    handlePortMenuBack();
                }
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) {
                return super.dispatchKeyEvent(event);
            }
            return true;
        }

        // TH15 style: Esc is only Esc. A tap on the dedicated Menu key (Android
        // KEYCODE_MENU, like the corner ≡ button) opens the port menu.
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (action == KeyEvent.ACTION_UP && !portMenuOpen) {
                openPortMenu();
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                tapEsc();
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

    // ------------------------------------------------------------ port menu

    private void openPortMenu() {
        if (portMenuOpen || mLayout == null) {
            return;
        }
        portMenuOpen = true;
        touchScreen = false;
        physicalScreen = false;
        capturingAction = -1;
        portKeysStatus = null;
        keyButtons = null;
        if (touchControls != null) {
            touchControls.cancelPending();
            touchControls.setVisibility(View.GONE);
        }
        updateEscVisibility();

        portMenuOverlay = new FrameLayout(this);
        // TH08 portmenu.rs: Color32::from_black_alpha(150).
        portMenuOverlay.setBackgroundColor(0x96000000);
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
        if (editingTouch) {
            finishTouchEditor();
            return;
        }
        capturingAction = -1;
        touchScreen = false;
        physicalScreen = false;
        portKeysStatus = null;
        keyButtons = null;
        if (portMenuOverlay != null && mLayout != null) {
            mLayout.removeView(portMenuOverlay);
        }
        portMenuOverlay = null;
        portMenuOpen = false;
        if (touchControls != null && touchButtonsEnabled) {
            touchControls.setVisibility(View.VISIBLE);
            touchControls.bringToFront();
        }
        updateEscVisibility();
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
        if (editingTouch) {
            finishTouchEditor();
            return;
        }
        if (touchScreen || physicalScreen) {
            showPortMenuMain();
            return;
        }
        closePortMenu();
    }

    private void showPortMenuMain() {
        touchScreen = false;
        physicalScreen = false;
        capturingAction = -1;
        portKeysStatus = null;
        keyButtons = null;
        if (portMenuOverlay == null) {
            return;
        }
        portMenuOverlay.removeAllViews();

        // Layout mirror of TH08 src/platform/portmenu.rs menu_ui():
        //   heading -> add_space(4) -> weak paused label -> add_space(12) ->
        //   strong "  Resume  " -> add_space(4) -> (touch_edit) -> add_space(4) ->
        //   (hitboxes) -> add_space(4) -> small weak key hint -> add_space(8) ->
        //   controller -> add_space(4) -> small weak version line.
        // TH07 has two extra pages where touch_edit/hitboxes sit in TH08.
        LinearLayout content = newPanelContent();
        content.addView(makeTitle(getString(R.string.port_menu_title), 18f));
        content.addView(spacer(pt(4)));
        content.addView(makeHint(getString(R.string.port_menu_paused)));
        content.addView(spacer(pt(12)));

        Button resume = makeButton("  " + getString(R.string.port_menu_resume) + "  ", true);
        resume.setOnClickListener(v -> closePortMenu());
        content.addView(resume);
        content.addView(spacer(pt(4)));

        Button touch = makeButton(getString(R.string.port_menu_keys), false);
        touch.setOnClickListener(v -> showTouchScreen());
        content.addView(touch);
        content.addView(spacer(pt(4)));

        Button physical = makeButton(getString(R.string.port_menu_physical), false);
        physical.setOnClickListener(v -> showPhysicalKeysScreen());
        content.addView(physical);
        content.addView(spacer(pt(4)));

        content.addView(makeSmallWeak(getString(R.string.port_menu_key_back)));
        content.addView(spacer(pt(8)));
        content.addView(makeBody(controllerLabel()));
        content.addView(spacer(pt(4)));
        content.addView(makeSmallWeak(getString(R.string.port_menu_version, versionName())));
        addPortMenuPanel(content);
    }

    /** Port menu page for the optional on-screen touch buttons. */
    private void showTouchScreen() {
        touchScreen = true;
        physicalScreen = false;
        capturingAction = -1;
        portKeysStatus = null;
        keyButtons = null;
        if (portMenuOverlay == null) {
            return;
        }
        portMenuOverlay.removeAllViews();

        LinearLayout content = newPanelContent();
        content.addView(makeTitle(getString(R.string.port_keys_title), 20));
        content.addView(makeHint(getString(R.string.port_keys_hint)));
        content.addView(spacer(dp(8)));

        Button toggle = makeButton(getString(touchButtonsEnabled
            ? R.string.port_touch_toggle_on : R.string.port_touch_toggle_off), touchButtonsEnabled);
        toggle.setOnClickListener(v -> {
            setTouchButtonsEnabled(!touchButtonsEnabled);
            showTouchScreen();
        });
        content.addView(toggle);
        content.addView(spacer(dp(6)));

        Button edit = makeButton(getString(R.string.port_touch_edit), false);
        edit.setEnabled(touchButtonsEnabled);
        edit.setAlpha(touchButtonsEnabled ? 1.0f : 0.45f);
        edit.setOnClickListener(v -> {
            if (touchButtonsEnabled) {
                startTouchEditor();
            }
        });
        content.addView(edit);
        content.addView(spacer(dp(12)));

        Button back = makeButton(getString(R.string.port_keys_back), true);
        back.setOnClickListener(v -> showPortMenuMain());
        content.addView(back);
        addPortMenuPanel(content);
    }

    // ------------------------------------------------------- layout editor

    private void startTouchEditor() {
        if (editingTouch || !touchButtonsEnabled || touchControls == null || mLayout == null) {
            return;
        }
        editingTouch = true;
        if (portMenuOverlay != null && portMenuOverlay.getParent() != null) {
            mLayout.removeView(portMenuOverlay);
        }
        touchControls.setVisibility(View.VISIBLE);
        touchControls.setEditMode(true);
        touchControls.bringToFront();

        touchEditorBar = buildTouchEditorBar();
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        params.addRule(RelativeLayout.CENTER_HORIZONTAL);
        params.setMargins(dp(4), dp(4), dp(4), dp(4));
        mLayout.addView(touchEditorBar, params);
        touchEditorBar.bringToFront();
        updateTouchEditorLabel();
    }

    private void finishTouchEditor() {
        if (!editingTouch) {
            return;
        }
        editingTouch = false;
        if (touchEditorBar != null && mLayout != null) {
            mLayout.removeView(touchEditorBar);
        }
        touchEditorBar = null;
        touchEditSelection = null;
        touchEditHideButton = null;
        if (touchControls != null) {
            touchControls.setEditMode(false);
            touchControls.setVisibility(View.GONE);
        }
        if (portMenuOverlay != null && mLayout != null && portMenuOverlay.getParent() == null) {
            mLayout.addView(portMenuOverlay, new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (portMenuOverlay != null) {
            portMenuOverlay.bringToFront();
        }
        showTouchScreen();
    }

    private LinearLayout buildTouchEditorBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.CENTER_HORIZONTAL);
        bar.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setCornerRadius(dp(16));
        background.setColor(0xF0181820);
        background.setStroke(Math.max(1, dp(1)), 0x55FFFFFF);
        bar.setBackground(background);

        bar.addView(makeHint(getString(R.string.port_touch_edit_hint)));
        touchEditSelection = makeHint("");
        touchEditSelection.setTextColor(0xFFFFD27A);
        bar.addView(touchEditSelection);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER);
        touchEditHideButton = makeCompactButton(getString(R.string.port_touch_hide), false);
        touchEditHideButton.setOnClickListener(v -> {
            if (touchControls != null) {
                touchControls.toggleSelectedVisibility();
            }
        });
        row1.addView(touchEditHideButton);
        Button smaller = makeCompactButton(getString(R.string.port_touch_smaller), false);
        smaller.setOnClickListener(v -> {
            if (touchControls != null) touchControls.adjustSelectedSize(-8);
        });
        row1.addView(smaller);
        Button bigger = makeCompactButton(getString(R.string.port_touch_bigger), false);
        bigger.setOnClickListener(v -> {
            if (touchControls != null) touchControls.adjustSelectedSize(8);
        });
        row1.addView(bigger);
        Button opaqueDown = makeCompactButton(getString(R.string.port_touch_opacity_down), false);
        opaqueDown.setOnClickListener(v -> {
            if (touchControls != null) touchControls.adjustSelectedOpacity(-0.1f);
        });
        row1.addView(opaqueDown);
        Button opaqueUp = makeCompactButton(getString(R.string.port_touch_opacity_up), false);
        opaqueUp.setOnClickListener(v -> {
            if (touchControls != null) touchControls.adjustSelectedOpacity(0.1f);
        });
        row1.addView(opaqueUp);
        bar.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER);
        Button reset = makeCompactButton(getString(R.string.port_keys_reset), false);
        reset.setOnClickListener(v -> {
            if (touchControls != null) {
                touchControls.resetLayout();
                updateTouchEditorLabel();
            }
        });
        row2.addView(reset);
        Button done = makeCompactButton(getString(R.string.port_touch_done), true);
        done.setOnClickListener(v -> finishTouchEditor());
        row2.addView(done);
        bar.addView(row2);
        return bar;
    }

    private void updateTouchEditorLabel() {
        if (!editingTouch || touchControls == null || touchEditSelection == null) {
            return;
        }
        int selected = touchControls.selected();
        String name = getString(TouchLayout.LABEL_RES[selected]);
        if (!touchControls.selectedVisible()) {
            name = name + " (" + getString(R.string.port_touch_hidden) + ")";
        }
        touchEditSelection.setText(getString(R.string.port_touch_selected, name));
        if (touchEditHideButton != null) {
            touchEditHideButton.setText(touchControls.selectedVisible()
                ? R.string.port_touch_hide : R.string.port_touch_show);
        }
    }

    private Button makeCompactButton(String text, boolean primary) {
        Button button = makeButton(text, primary);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(3), dp(2), dp(3), dp(2));
        button.setLayoutParams(params);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        button.setMinHeight(dp(34));
        button.setMinimumHeight(dp(34));
        button.setPadding(dp(9), dp(4), dp(9), dp(4));
        return button;
    }

    // -------------------------------------- physical keyboard / pad remapping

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

    private void showPhysicalKeysScreen() {
        touchScreen = false;
        physicalScreen = true;
        capturingAction = -1;
        if (portMenuOverlay == null) {
            return;
        }
        portMenuOverlay.removeAllViews();

        LinearLayout content = newPanelContent();
        content.addView(makeTitle(getString(R.string.port_physical_title), 20));
        content.addView(makeHint(getString(R.string.port_physical_hint)));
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
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // egui::Area anchored CENTER_CENTER; Frame::popup wraps its content.
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        portMenuOverlay.addView(scroll, params);
    }

    private LinearLayout newPanelContent() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        // Frame::popup(...).inner_margin(Margin::same(16)) in egui points.
        int pad = pt(16);
        content.setPadding(pad, pad, pad, pad);
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setCornerRadius(Math.max(1, pt(6)));
        background.setColor(0xFF1B1B1B);
        background.setStroke(Math.max(1, pt(1)), 0xFF3C3C3C);
        content.setBackground(background);
        return content;
    }

    /** egui zoom: window pixels per egui point (launcher.rs zoom()). */
    private float zoom() {
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        return Math.max(0.5f, Math.min(metrics.widthPixels / 640f, metrics.heightPixels / 480f));
    }

    private int pt(float points) {
        return Math.round(points * zoom());
    }

    /** ui.heading(...): proportional 18 pt, default text colour. */
    private TextView makeTitle(String text, float sizePt) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizePt * zoom());
        view.setTextColor(0xFFD4D4D4);
        view.setTypeface(Typeface.DEFAULT);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, 0, 0, 0);
        return view;
    }

    /** RichText::new(...).weak(): body 14 pt, weak text colour. */
    private TextView makeHint(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f * zoom());
        view.setTextColor(0xFF8C8C8C);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, pt(1), 0, pt(1));
        view.setMaxWidth(pt(300));
        return view;
    }

    /** ui.label(...): body 14 pt, normal text colour. */
    private TextView makeBody(String text) {
        TextView view = makeHint(text);
        view.setTextColor(0xFFC8C8C8);
        return view;
    }

    /** RichText::new(...).small().weak(): 9 pt, weak text colour. */
    private TextView makeSmallWeak(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9f * zoom());
        view.setTextColor(0xFF8C8C8C);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, pt(1), 0, pt(1));
        return view;
    }

    private View spacer(int heightPx) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, heightPx));
        return view;
    }

    /**
     * egui dark inactive button: gray60 fill, 2 pt corner, 14 pt body text and
     * wrap-content size. "strong" is RichText::strong() (bold Resume).
     */
    private Button makeButton(String text, boolean strong) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f * zoom());
        button.setTextColor(0xFFC8C8C8);
        button.setTypeface(strong ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        button.setGravity(Gravity.CENTER);
        button.setPadding(pt(6), pt(2), pt(6), pt(2));
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);

        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setCornerRadius(Math.max(1, pt(2)));
        background.setColor(0xFF3C3C3C);
        button.setBackground(background);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, pt(1), 0, pt(1));
        button.setLayoutParams(params);
        return button;
    }

    /** TH08 i18n "controller": "Controller: {name}" / no_controller "none". */
    private String controllerLabel() {
        String name = null;
        try {
            int[] ids = InputDevice.getDeviceIds();
            for (int id : ids) {
                InputDevice device = InputDevice.getDevice(id);
                if (device != null
                    && (device.getSources() & InputDevice.SOURCE_GAMEPAD)
                        == InputDevice.SOURCE_GAMEPAD) {
                    name = device.getName();
                    break;
                }
            }
        } catch (Throwable ignored) {
        }
        return getString(R.string.port_menu_controller,
            name != null ? name : getString(R.string.port_menu_no_controller));
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * The game logic is a fixed 60 Hz clock. Ask the panel for a 60 Hz mode so
     * a 90/120 Hz display does not present frames in a 1-2-1 pattern, and ask
     * the surface itself for a fixed 60 Hz source. Same approach as the TH10 /
     * TH15 ports; failures are harmless (the game then follows the panel).
     */
    private void requestDisplayRefreshRate() {
        if (Build.VERSION.SDK_INT < 23) {
            return;
        }
        try {
            android.view.Display display = getWindowManager().getDefaultDisplay();
            android.view.Display.Mode best = null;
            for (android.view.Display.Mode mode : display.getSupportedModes()) {
                if (Math.abs(mode.getRefreshRate() - 60f) <= 1f) {
                    if (best == null || mode.getModeId() < best.getModeId()) {
                        best = mode;
                    }
                }
            }
            if (best != null) {
                WindowManager.LayoutParams params = getWindow().getAttributes();
                if (params.preferredDisplayModeId != best.getModeId()) {
                    params.preferredDisplayModeId = best.getModeId();
                    getWindow().setAttributes(params);
                }
            }
        } catch (Throwable ignored) {
        }
        if (Build.VERSION.SDK_INT < 30) {
            return;
        }
        for (final long delay : new long[]{600, 2000}) {
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    Surface surface = (mSurface != null) ? mSurface.getHolder().getSurface() : null;
                    if (surface != null && surface.isValid()) {
                        if (Build.VERSION.SDK_INT >= 31) {
                            surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                                    Surface.CHANGE_FRAME_RATE_ALWAYS);
                        } else {
                            surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }, delay);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
