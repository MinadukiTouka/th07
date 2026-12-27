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
 * Tapping the ≡ menu key opens the port menu over a held game. Besides Resume,
 * the menu can switch on the on-screen touch buttons (off by default) and edit
 * their layout (drag to move, size, opacity, show/hide, reset). The buttons and
 * their layout editor are copied from the TH15 port (same module as TH10); only
 * the selected-control highlight colour is changed to sakura pink.
 */
public class PerfectCherryBlossom extends SDLActivity {
    private static final String PREFS = "port";
    private static final String KEY_LEFT_HANDED = "left_handed";
    private static final String KEY_UI_LANGUAGE = "ui_language";
    private static final String KEY_ALLOW_BOTH = "touch_allow_both";
    private static native void nativeSetPortMenu(boolean open);
    private static native void nativeSetTouchButtons(boolean enabled);
    private static native void nativeSetOverlayActions(int mask);
    private static native void nativeSetAllowBothControls(boolean allow);
    private static native void nativeSetOverlayShotEnabled(boolean enabled);

    private Button escButton;
    private Button escMenuButton;
    private LinearLayout escOverlay;
    private Handler handler;

    // Port menu overlay (views added on top of SDLActivity's mLayout).
    private FrameLayout portMenuOverlay;
    private boolean portMenuOpen;
    private boolean touchScreen;

    // Optional on-screen touch buttons (TH15/TH10 module).
    private TouchButtons touchButtons;
    private TouchButtonOverlay touchOverlay;
    private boolean touchEditing;
    private LinearLayout touchEditPanel;
    private TextView touchEditStatus;
    // Off by default: the buttons and the TH10 gesture system are isolated.
    // When on (port menu toggle) both schemes stay active at the same time.
    private boolean allowBothControls;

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
        touchButtons = new TouchButtons(this);
        allowBothControls = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getBoolean(KEY_ALLOW_BOTH, false);
        keyMap = new PortKeyMap(this);
        addEscOverlay();
        syncTouchOverlay();
        requestDisplayRefreshRate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (touchButtons != null) {
            touchButtons.reload();
        }
        allowBothControls = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getBoolean(KEY_ALLOW_BOTH, false);
        placeEscOverlay();
        pushTouchButtonsEnabled();
        pushAllowBothControls();
        syncTouchOverlay();
        requestDisplayRefreshRate();
    }

    @Override
    protected void onPause() {
        if (touchOverlay != null) {
            touchOverlay.releaseTouches();
        }
        pushOverlayMask(0);
        if (touchEditing && touchButtons != null) {
            touchButtons.save();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (touchOverlay != null) {
            touchOverlay.releaseTouches();
        }
        pushOverlayMask(0);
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
            if (touchOverlay != null) {
                touchOverlay.releaseTouches();
            }
            pushOverlayMask(0);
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
        // TH15/TH10 touch-button canvas first, below the corner pair.
        touchOverlay = new TouchButtonOverlay(this, touchButtons);
        touchOverlay.setListener(new TouchButtonOverlay.Listener() {
            @Override public void onTouchActionMask(int mask) { pushOverlayMask(mask); }
            @Override public void onSelectionChanged(int index) { updateTouchEditorStatus(); }
            @Override public void onLayoutChanged() {
                touchButtons.save();
                updateTouchEditorStatus();
            }
        });
        touchOverlay.setVisibility(View.GONE);
        mLayout.addView(touchOverlay, new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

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
        syncTouchOverlay();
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
        syncTouchOverlay();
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

    // TH15/TH10 on-screen buttons module. The canvas overlay's Listener gives
    // the held-action mask (TH15 bit layout) and edit callbacks.

    private void pushOverlayMask(int mask) {
        try {
            nativeSetOverlayActions(mask);
        } catch (Throwable ignored) {
        }
    }

    private void pushTouchButtonsEnabled() {
        try {
            // On-screen buttons and the TH10 gesture system are mutually
            // exclusive: enabling the buttons switches gestures off natively.
            nativeSetTouchButtons(touchButtons != null && touchButtons.isEnabled());
        } catch (Throwable ignored) {
        }
        pushOverlayShotEnabled();
    }

    private void pushAllowBothControls() {
        try {
            nativeSetAllowBothControls(allowBothControls);
        } catch (Throwable ignored) {
        }
        pushOverlayShotEnabled();
    }

    /**
     * Tells native whether the on-screen Z (Shot) button is currently enabled.
     * With "both control schemes" on and Z enabled, the gesture policy must
     * not auto-fire (the Z button handles shooting); dragging still moves.
     */
    private void pushOverlayShotEnabled() {
        boolean shot = touchButtons != null && touchButtons.isEnabled()
            && touchButtons.control(TouchButtons.SHOT).visible;
        try {
            nativeSetOverlayShotEnabled(shot);
        } catch (Throwable ignored) {
        }
    }

    /** TH15's syncTouchOverlay: show/hide the canvas and keep the corner pair on top. */
    private void syncTouchOverlay() {
        if (mLayout == null || touchOverlay == null) {
            return;
        }
        touchOverlay.setEditMode(touchEditing && portMenuOpen);
        boolean visible = (touchEditing && portMenuOpen)
            || (!portMenuOpen && touchButtons != null && touchButtons.isEnabled());
        touchOverlay.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) {
            touchOverlay.releaseTouches();
        }
        touchOverlay.invalidate();
        if (visible) {
            touchOverlay.bringToFront();
        }
        updateEscVisibility();
        if (portMenuOpen && portMenuOverlay != null && !touchEditing
            && portMenuOverlay.getParent() != null) {
            portMenuOverlay.bringToFront();
        }
        if (touchEditing && touchEditPanel != null) {
            touchEditPanel.bringToFront();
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
        pushOverlayMask(0);
        if (touchOverlay != null) {
            touchOverlay.releaseTouches();
        }
        syncTouchOverlay();

        portMenuOverlay = new FrameLayout(this);
        // TH08 portmenu.rs: Color32::from_black_alpha(150).
        portMenuOverlay.setBackgroundColor(0x96000000);
        portMenuOverlay.setClickable(true);
        mLayout.addView(portMenuOverlay, new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        portMenuOverlay.bringToFront();
        showPortMenuMain();
        syncTouchOverlay();
        try {
            nativeSetPortMenu(true);
        } catch (Throwable ignored) {
        }
    }

    private void closePortMenu() {
        if (!portMenuOpen) {
            return;
        }
        if (touchEditing) {
            finishTouchLayoutEdit();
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
        syncTouchOverlay();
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
        if (touchEditing) {
            finishTouchLayoutEdit();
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

    /** Port menu page for the optional on-screen touch buttons (TH15/TH10 module). */
    private void showTouchScreen() {
        touchScreen = true;
        physicalScreen = false;
        capturingAction = -1;
        portKeysStatus = null;
        keyButtons = null;
        if (portMenuOverlay == null) {
            return;
        }
        if (portMenuOverlay.getParent() == null && mLayout != null) {
            mLayout.addView(portMenuOverlay, new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        portMenuOverlay.bringToFront();
        portMenuOverlay.removeAllViews();
        syncTouchOverlay();

        final boolean on = touchButtons != null && touchButtons.isEnabled();
        LinearLayout content = newPanelContent();
        content.addView(makeTitle(getString(R.string.port_keys_title), 18f));
        content.addView(spacer(pt(4)));
        content.addView(makeTouchText(getString(R.string.port_keys_hint)));
        content.addView(spacer(pt(12)));

        Button toggle = makeButton(getString(R.string.port_keys_title) + ": "
            + getString(on ? R.string.port_touch_on : R.string.port_touch_off), on);
        toggle.setOnClickListener(v -> {
            touchButtons.setEnabled(!on);
            touchButtons.save();
            if (touchOverlay != null) touchOverlay.releaseTouches();
            pushOverlayMask(0);
            pushTouchButtonsEnabled();
            syncTouchOverlay();
            showTouchScreen();
        });
        content.addView(toggle);
        content.addView(spacer(pt(4)));

        // Optional escape hatch, OFF by default: keep the two control schemes
        // isolated unless the player explicitly asks for both at once.
        Button both = makeButton(getString(R.string.port_touch_both) + ": "
            + getString(allowBothControls ? R.string.port_touch_on : R.string.port_touch_off),
            allowBothControls);
        both.setOnClickListener(v -> {
            allowBothControls = !allowBothControls;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putBoolean(KEY_ALLOW_BOTH, allowBothControls).apply();
            pushAllowBothControls();
            showTouchScreen();
        });
        content.addView(both);
        content.addView(spacer(pt(4)));

        Button edit = makeButton(getString(R.string.port_touch_edit), false);
        edit.setOnClickListener(v -> beginTouchLayoutEdit());
        content.addView(edit);
        content.addView(spacer(pt(4)));

        Button reset = makeButton(getString(R.string.port_keys_reset), false);
        reset.setOnClickListener(v -> {
            touchButtons.resetLayout();
            touchButtons.save();
            pushOverlayShotEnabled();
            if (touchOverlay != null) touchOverlay.invalidate();
            syncTouchOverlay();
            showTouchScreen();
        });
        content.addView(reset);
        content.addView(spacer(pt(12)));

        for (int i = 0; i < TouchButtons.COUNT; i++) {
            final int index = i;
            String label = TouchButtons.LABEL_RES[i] == 0
                ? getString(R.string.touch_ctl_stick)
                : getString(TouchButtons.LABEL_RES[i]);
            String state = touchButtons.control(i).visible
                ? getString(R.string.port_touch_shown) : getString(R.string.port_touch_hidden);
            Button row = makeButton(label + "  ·  " + state, false);
            row.setOnClickListener(v -> {
                touchButtons.toggleVisible(index);
                touchButtons.save();
                pushOverlayShotEnabled();
                if (touchOverlay != null) touchOverlay.invalidate();
                syncTouchOverlay();
                showTouchScreen();
            });
            content.addView(row);
            content.addView(spacer(pt(3)));
        }
        content.addView(spacer(pt(7)));

        Button back = makeButton(getString(R.string.port_keys_back), false);
        back.setOnClickListener(v -> showPortMenuMain());
        content.addView(back);
        content.addView(spacer(pt(4)));
        addPortMenuPanel(content);
    }

    // ------------------------------------------------ layout editor (TH15/TH10)

    private void beginTouchLayoutEdit() {
        if (touchEditing) return;
        if (portMenuOverlay != null && portMenuOverlay.getParent() != null) {
            mLayout.removeView(portMenuOverlay);
        }
        touchEditing = true;
        showTouchEditorPanel();
        syncTouchOverlay();
        updateTouchEditorStatus();
    }

    private void finishTouchLayoutEdit() {
        if (!touchEditing) return;
        touchEditing = false;
        touchButtons.save();
        if (touchOverlay != null) touchOverlay.setEditMode(false);
        removeTouchEditorPanel();
        showTouchScreen();
        syncTouchOverlay();
    }

    /** Top floating editor toolbar. It never sends input bits; only edits layout. */
    private void showTouchEditorPanel() {
        if (touchEditPanel != null) return;
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(pt(8), pt(6), pt(8), pt(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1B1B1B);
        bg.setCornerRadius(Math.max(1, pt(6)));
        bg.setStroke(Math.max(1, pt(1)), 0xFF3C3C3C);
        panel.setBackground(bg);
        panel.setElevation(pt(8));
        touchEditStatus = new TextView(this);
        touchEditStatus.setTextColor(0xFFD4D4D4);
        touchEditStatus.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f * zoom());
        touchEditStatus.setGravity(Gravity.CENTER);
        touchEditStatus.setIncludeFontPadding(false);
        touchEditStatus.setPadding(pt(4), 0, pt(4), 0);
        panel.addView(touchEditStatus, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView help = new TextView(this);
        help.setText(getString(R.string.port_touch_edit_hint));
        help.setTextColor(0xFFD4D4D4);
        help.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f * zoom());
        help.setGravity(Gravity.CENTER);
        help.setIncludeFontPadding(false);
        help.setPadding(pt(6), pt(4), pt(6), pt(4));
        help.setMaxWidth(pt(320));
        panel.addView(help, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER);
        tools.addView(editorButton(getString(R.string.port_touch_smaller), () -> adjustTouchButton(0)));
        tools.addView(editorButton(getString(R.string.port_touch_bigger), () -> adjustTouchButton(1)));
        tools.addView(editorButton(getString(R.string.port_touch_toggle), () -> adjustTouchButton(2)));
        tools.addView(editorButton(getString(R.string.port_touch_opacity_down), () -> adjustTouchButton(3)));
        tools.addView(editorButton(getString(R.string.port_touch_opacity_up), () -> adjustTouchButton(4)));
        tools.addView(editorButton(getString(R.string.port_touch_done), this::finishTouchLayoutEdit));
        panel.addView(tools, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        params.addRule(RelativeLayout.CENTER_HORIZONTAL);
        params.setMargins(pt(8), pt(8), pt(8), pt(8));
        mLayout.addView(panel, params);
        panel.bringToFront();
        touchEditPanel = panel;
    }

    private Button editorButton(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f * zoom());
        b.setTextColor(0xFFC8C8C8);
        b.setTypeface(Typeface.DEFAULT);
        b.setIncludeFontPadding(false);
        b.setPadding(pt(8), pt(2), pt(8), pt(2));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(pt(20));
        b.setMinimumHeight(pt(20));
        b.setElevation(0f);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(Math.max(1, pt(2)));
        bg.setColor(0xFF3C3C3C);
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(pt(4), pt(1), pt(4), pt(1));
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void adjustTouchButton(int operation) {
        int index = touchOverlay == null ? -1 : touchOverlay.selectedIndex();
        if (index < 0 || index >= TouchButtons.COUNT) return;
        int width = touchOverlay.getWidth(), height = touchOverlay.getHeight();
        float density = getResources().getDisplayMetrics().density;
        switch (operation) {
            case 0: touchButtons.resizeBy(index, -TouchButtons.SIZE_STEP_DP, density, width, height); break;
            case 1: touchButtons.resizeBy(index, TouchButtons.SIZE_STEP_DP, density, width, height); break;
            case 2: touchButtons.toggleVisible(index); break;
            case 3: touchButtons.opacityBy(index, -TouchButtons.OPACITY_STEP); break;
            case 4: touchButtons.opacityBy(index, TouchButtons.OPACITY_STEP); break;
            default: return;
        }
        touchButtons.save();
        pushOverlayShotEnabled();
        touchOverlay.invalidate();
        updateTouchEditorStatus();
    }

    private void updateTouchEditorStatus() {
        if (touchEditStatus == null || touchOverlay == null) return;
        int index = touchOverlay.selectedIndex();
        if (index < 0 || index >= TouchButtons.COUNT) {
            touchEditStatus.setText(getString(R.string.port_touch_edit_hint));
            return;
        }
        TouchButtons.Control c = touchButtons.control(index);
        String label = TouchButtons.LABEL_RES[index] == 0
            ? getString(R.string.touch_ctl_stick)
            : getString(TouchButtons.LABEL_RES[index]);
        touchEditStatus.setText(getString(R.string.port_touch_selected,
            label, Math.round(c.diameterDp), Math.round(c.opacity * 100f),
            getString(c.visible ? R.string.port_touch_shown : R.string.port_touch_hidden)));
    }

    private void removeTouchEditorPanel() {
        if (touchEditPanel == null) return;
        ViewGroup parent = (ViewGroup) touchEditPanel.getParent();
        if (parent != null) parent.removeView(touchEditPanel);
        touchEditPanel = null;
        touchEditStatus = null;
    }

    /** TH15 touch-page help: 13 pt, normal text colour. */
    private TextView makeTouchText(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f * zoom());
        view.setTextColor(0xFFD4D4D4);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, pt(1), 0, pt(1));
        view.setMaxWidth(pt(310));
        return view;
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
