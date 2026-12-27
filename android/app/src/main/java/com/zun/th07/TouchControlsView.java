package com.zun.th07;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * TH08-style optional on-screen touch buttons.
 *
 * The view is added above the SDL surface (below the port menu overlay). Its
 * buttons stand in for physical keys: Shot = Z, Bomb = X, Focus = Shift, Skip =
 * Ctrl, Pause = Esc (tap), Menu opens the port menu directly. Pause long-press
 * (600 ms) also opens the port menu.
 *
 * In edit mode (entered from the port menu) buttons only move/select; drag
 * changes the centre, the editor bar changes size/opacity/visibility.
 */
final class TouchControlsView extends FrameLayout {
    interface Host {
        void touchKeyDown(int keyCode);
        void touchKeyUp(int keyCode);
        void touchOpenPortMenu();
        void touchTapEsc();
        void touchSelectionChanged();
    }

    private static final long PAUSE_LONG_PRESS_MS = 600;

    private static final int[] KEYCODES = {
        KeyEvent.KEYCODE_Z,
        KeyEvent.KEYCODE_X,
        KeyEvent.KEYCODE_SHIFT_LEFT,
        KeyEvent.KEYCODE_CTRL_LEFT,
        KeyEvent.KEYCODE_ESCAPE,
        0
    };

    private final TouchLayout layout;
    private final Host host;
    private final TextView[] buttons = new TextView[TouchLayout.COUNT];
    private final boolean[] keyDownState = new boolean[TouchLayout.COUNT];
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean editMode;
    private int selected = TouchLayout.SHOT;
    private int dragButton = -1;
    private float grabDx;
    private float grabDy;

    private boolean pauseHeld;
    private boolean pauseLongPressed;
    private Runnable pauseHold;

    TouchControlsView(Context context, TouchLayout layout, Host host) {
        super(context);
        this.layout = layout;
        this.host = host;
        setClickable(false);
        setFocusable(false);
        setClipChildren(false);

        for (int i = 0; i < TouchLayout.COUNT; i++) {
            final int index = i;
            TextView button = new TextView(context);
            button.setGravity(Gravity.CENTER);
            button.setTextColor(0xFFFFFFFF);
            button.setTypeface(Typeface.DEFAULT_BOLD);
            button.setIncludeFontPadding(false);
            button.setAllCaps(false);
            button.setPadding(dp(2), dp(2), dp(2), dp(2));
            button.setFocusable(false);
            button.setClickable(true);
            button.setOnTouchListener((v, event) -> onButtonTouch(index, (TextView) v, event));
            buttons[i] = button;
            addView(button, new FrameLayout.LayoutParams(dp(layout.sizeDp[i]), dp(layout.sizeDp[i])));
        }
        refresh();
    }

    void setEditMode(boolean edit) {
        if (edit == editMode) {
            return;
        }
        cancelPendingInputs();
        editMode = edit;
        if (edit) {
            if (!layout.visible[selected]) {
                for (int i = 0; i < TouchLayout.COUNT; i++) {
                    if (layout.visible[i]) {
                        selected = i;
                        break;
                    }
                }
            }
        }
        refresh();
        if (edit) {
            host.touchSelectionChanged();
        }
    }

    boolean isEditMode() {
        return editMode;
    }

    void cancelPending() {
        cancelPendingInputs();
    }

    int selected() {
        return selected;
    }

    boolean selectedVisible() {
        return layout.visible[selected];
    }

    void adjustSelectedSize(int deltaDp) {
        layout.sizeDp[selected] = TouchLayout.clampSize(layout.sizeDp[selected] + deltaDp);
        layout.save();
        refresh();
    }

    void adjustSelectedOpacity(float delta) {
        layout.opacity[selected] = TouchLayout.clampOpacity(layout.opacity[selected] + delta);
        layout.save();
        refresh();
    }

    void toggleSelectedVisibility() {
        if (selected == TouchLayout.MENU) {
            return;
        }
        layout.visible[selected] = !layout.visible[selected];
        layout.save();
        refresh();
        host.touchSelectionChanged();
    }

    void resetLayout() {
        layout.resetDefaults();
        refresh();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        refresh();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelPendingInputs();
        super.onDetachedFromWindow();
    }

    private void cancelPendingInputs() {
        for (int i = 0; i < TouchLayout.COUNT; i++) {
            if (keyDownState[i]) {
                host.touchKeyUp(KEYCODES[i]);
                keyDownState[i] = false;
            }
            if (buttons[i] != null) {
                buttons[i].setPressed(false);
            }
        }
        if (pauseHold != null) {
            handler.removeCallbacks(pauseHold);
            pauseHold = null;
        }
        pauseHeld = false;
        pauseLongPressed = false;
        dragButton = -1;
    }

    private boolean onButtonTouch(int index, TextView button, MotionEvent event) {
        final int action = event.getActionMasked();
        switch (action) {
        case MotionEvent.ACTION_DOWN:
            button.setPressed(true);
            if (editMode) {
                selected = index;
                dragButton = index;
                int[] loc = new int[2];
                button.getLocationOnScreen(loc);
                grabDx = event.getRawX() - (loc[0] + button.getWidth() / 2f);
                grabDy = event.getRawY() - (loc[1] + button.getHeight() / 2f);
                refresh();
                host.touchSelectionChanged();
                return true;
            }
            if (index == TouchLayout.MENU) {
                host.touchOpenPortMenu();
            } else if (index == TouchLayout.PAUSE) {
                pauseHeld = true;
                pauseLongPressed = false;
                if (pauseHold != null) {
                    handler.removeCallbacks(pauseHold);
                }
                pauseHold = () -> {
                    if (pauseHeld && !pauseLongPressed) {
                        pauseLongPressed = true;
                        host.touchOpenPortMenu();
                    }
                };
                handler.postDelayed(pauseHold, PAUSE_LONG_PRESS_MS);
            } else {
                if (!keyDownState[index]) {
                    keyDownState[index] = true;
                    host.touchKeyDown(KEYCODES[index]);
                }
            }
            return true;

        case MotionEvent.ACTION_MOVE:
            if (editMode && dragButton == index) {
                int[] own = new int[2];
                getLocationOnScreen(own);
                float cx = event.getRawX() - grabDx - own[0];
                float cy = event.getRawY() - grabDy - own[1];
                float half = dp(layout.sizeDp[index]) / 2f;
                cx = Math.max(half, Math.min(getWidth() - half, cx));
                cy = Math.max(half, Math.min(getHeight() - half, cy));
                if (getWidth() > 0 && getHeight() > 0) {
                    layout.x[index] = TouchLayout.clamp01(cx / getWidth());
                    layout.y[index] = TouchLayout.clamp01(cy / getHeight());
                    layoutButton(index, button);
                }
                return true;
            }
            return true;

        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
            button.setPressed(false);
            if (editMode) {
                if (dragButton == index) {
                    dragButton = -1;
                    layout.save();
                }
                refresh();
                return true;
            }
            if (index == TouchLayout.PAUSE) {
                if (pauseHold != null) {
                    handler.removeCallbacks(pauseHold);
                    pauseHold = null;
                }
                boolean wasLong = pauseLongPressed;
                pauseHeld = false;
                pauseLongPressed = false;
                if (action == MotionEvent.ACTION_UP && !wasLong) {
                    host.touchTapEsc();
                }
            } else if (index != TouchLayout.MENU && keyDownState[index]) {
                keyDownState[index] = false;
                host.touchKeyUp(KEYCODES[index]);
            }
            return true;

        default:
            return false;
        }
    }

    void refresh() {
        for (int i = 0; i < TouchLayout.COUNT; i++) {
            layoutButton(i, buttons[i]);
        }
    }

    private void layoutButton(int index, TextView button) {
        if (button == null || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        int size = dp(layout.sizeDp[index]);
        float half = size / 2f;
        float cx = Math.max(half, Math.min(getWidth() - half, layout.x[index] * getWidth()));
        float cy = Math.max(half, Math.min(getHeight() - half, layout.y[index] * getHeight()));
        // Keep the saved centre inside the screen too: growing a button near an
        // edge is clamped here rather than leaving an off-screen centre behind.
        layout.x[index] = TouchLayout.clamp01(cx / getWidth());
        layout.y[index] = TouchLayout.clamp01(cy / getHeight());
        int left = Math.round(cx - size / 2f);
        int top = Math.round(cy - size / 2f);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size);
        params.leftMargin = left;
        params.topMargin = top;
        params.gravity = Gravity.TOP | Gravity.START;
        button.setLayoutParams(params);

        button.setText(getResources().getString(TouchLayout.LABEL_RES[index]));
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(11f, layout.sizeDp[index] * 0.26f));
        button.setAlpha(editMode
            ? (layout.visible[index] ? Math.max(layout.opacity[index], 0.35f) : 0.25f)
            : (layout.visible[index] ? layout.opacity[index] : 0f));
        button.setVisibility(editMode || layout.visible[index] ? View.VISIBLE : View.INVISIBLE);

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(index == selected && editMode ? 0x88B06080 : 0x66000000);
        int strokeWidth = dp(editMode && index == selected ? 3 : 2);
        int strokeColor = editMode && index == selected ? 0xFFFFD27A : 0xCCFFFFFF;
        circle.setStroke(Math.max(1, strokeWidth), strokeColor);
        button.setBackground(circle);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
