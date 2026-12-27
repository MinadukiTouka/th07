package com.zun.th07;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.SparseIntArray;
import android.view.MotionEvent;
import android.view.View;

/**
 * Full-screen transparent overlay for the optional touch buttons, copied from
 * the TH15 port (TH10's revised action labels). In play mode only visible controls are
 * drawn/hit-tested and every finger maps to its own control so Shot+Focus etc.
 * can be held together. In edit mode hidden controls are ghosts, the selected
 * control can be dragged, and no game actions are sent.
 */
final class TouchButtonOverlay extends View {
    interface Listener {
        void onTouchActionMask(int mask);
        void onSelectionChanged(int index);
        void onLayoutChanged();
    }

    private final TouchButtons buttons;
    private final float density;
    private final SparseIntArray pointers = new SparseIntArray();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;
    private boolean editMode;
    private int selectedIndex = -1;
    private int dragPointer = -1;
    private float lastX, lastY;
    // Joystick pointer and its offset from the stick centre (view pixels).
    private int joyPointer = -1;
    private float joyDx, joyDy;

    TouchButtonOverlay(Context context, TouchButtons buttons) {
        super(context);
        this.buttons = buttons;
        density = context.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
    }

    void setListener(Listener value) { listener = value; }

    void setEditMode(boolean editing) {
        if (editMode == editing) return;
        boolean hadPointers = pointers.size() > 0;
        pointers.clear();
        dragPointer = -1;
        joyPointer = -1;
        joyDx = joyDy = 0f;
        editMode = editing;
        selectedIndex = -1;
        if (editMode) {
            for (int i = 0; i < TouchButtons.COUNT; i++) {
                if (buttons.control(i).visible) { selectedIndex = i; break; }
            }
            if (selectedIndex < 0) selectedIndex = 0;
        }
        if (hadPointers && listener != null) listener.onTouchActionMask(0);
        invalidate();
        if (listener != null) listener.onSelectionChanged(selectedIndex);
    }

    boolean isEditMode() { return editMode; }
    int selectedIndex() { return selectedIndex; }

    void releaseTouches() {
        boolean hadPointers = pointers.size() > 0;
        pointers.clear();
        dragPointer = -1;
        joyPointer = -1;
        joyDx = joyDy = 0f;
        if (hadPointers && listener != null) listener.onTouchActionMask(0);
        invalidate();
    }

    private void updateJoy(float x, float y) {
        TouchButtons.Control c = buttons.control(TouchButtons.JOYSTICK);
        joyDx = x - c.x * getWidth();
        joyDy = y - c.y * getHeight();
    }

    private int mask() {
        int value = 0;
        for (int i = 0; i < pointers.size(); i++) {
            int index = pointers.valueAt(i);
            if (index == TouchButtons.JOYSTICK) {
                // Digital 8-way: the same four direction bits the arrow keys
                // produce; the dead zone is 30% of the stick radius.
                TouchButtons.Control c = buttons.control(index);
                float dead = Math.max(radius(c) * 0.30f, 8f * density);
                if (joyDx < -dead) value |= TouchButtons.JOYSTICK_BITS[2];
                if (joyDx > dead) value |= TouchButtons.JOYSTICK_BITS[3];
                if (joyDy < -dead) value |= TouchButtons.JOYSTICK_BITS[0];
                if (joyDy > dead) value |= TouchButtons.JOYSTICK_BITS[1];
            } else {
                value |= TouchButtons.ACTION_MASKS[index];
            }
        }
        return value;
    }

    private void publishMask() {
        if (listener != null) listener.onTouchActionMask(mask());
    }

    private float radius(TouchButtons.Control c) {
        return c.diameterDp * density * 0.5f;
    }

    private int hitControl(float x, float y, boolean includeHidden) {
        float bestDistance = Float.MAX_VALUE;
        int best = -1;
        for (int i = 0; i < TouchButtons.COUNT; i++) {
            TouchButtons.Control c = buttons.control(i);
            if (!includeHidden && !c.visible) continue;
            float r = Math.max(radius(c), 24f * density);
            float dx = x - c.x * getWidth();
            float dy = y - c.y * getHeight();
            float distance = (dx * dx + dy * dy) / (r * r);
            if (distance <= 1f && distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }

    private boolean isPressed(int index) {
        for (int i = 0; i < pointers.size(); i++) if (pointers.valueAt(i) == index) return true;
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (editMode) return editTouch(event);
        if (!buttons.isEnabled()) return false;
        final int action = event.getActionMasked();
        final int pointerIndex = event.getActionIndex();
        final int pointerId = event.getPointerId(pointerIndex);
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int hit = hitControl(event.getX(pointerIndex), event.getY(pointerIndex), false);
            if (hit >= 0) {
                pointers.put(pointerId, hit);
                if (hit == TouchButtons.JOYSTICK) {
                    joyPointer = pointerId;
                    updateJoy(event.getX(pointerIndex), event.getY(pointerIndex));
                }
                publishMask();
                invalidate();
                return true;
            }
            // Do not swallow an additional finger in the transparent canvas:
            // letting the ViewGroup skip this child keeps drag/shoot gestures
            // on the SDL surface usable while another finger holds a button.
            return false;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            int old = pointers.indexOfKey(pointerId);
            if (old >= 0) pointers.removeAt(old);
            if (pointerId == joyPointer) {
                joyPointer = -1;
                joyDx = joyDy = 0f;
            }
            publishMask();
            invalidate();
            return old >= 0 || pointers.size() > 0;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (joyPointer >= 0) {
                int idx = event.findPointerIndex(joyPointer);
                if (idx >= 0) {
                    updateJoy(event.getX(idx), event.getY(idx));
                    publishMask();
                    invalidate();
                }
            }
            return pointers.size() > 0;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            releaseTouches();
            return true;
        }
        return pointers.size() > 0;
    }

    private boolean editTouch(MotionEvent event) {
        final int action = event.getActionMasked();
        final int pointerIndex = event.getActionIndex();
        final int pointerId = event.getPointerId(pointerIndex);
        if (action == MotionEvent.ACTION_DOWN) {
            int hit = hitControl(event.getX(pointerIndex), event.getY(pointerIndex), true);
            if (hit < 0) return false;
            selectedIndex = hit;
            dragPointer = pointerId;
            lastX = event.getX(pointerIndex);
            lastY = event.getY(pointerIndex);
            invalidate();
            if (listener != null) listener.onSelectionChanged(selectedIndex);
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) return dragPointer >= 0;
        if (action == MotionEvent.ACTION_MOVE && pointerId == dragPointer && selectedIndex >= 0) {
            float x = event.getX(pointerIndex), y = event.getY(pointerIndex);
            buttons.moveBy(selectedIndex, x - lastX, y - lastY, density, getWidth(), getHeight());
            lastX = x;
            lastY = y;
            invalidate();
            return true;
        }
        if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)
                && pointerId == dragPointer) {
            dragPointer = -1;
            if (listener != null) listener.onLayoutChanged();
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            dragPointer = -1;
            if (listener != null) listener.onLayoutChanged();
            return true;
        }
        return dragPointer >= 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (editMode) canvas.drawColor(0x66000000);
        for (int i = 0; i < TouchButtons.COUNT; i++) {
            TouchButtons.Control c = buttons.control(i);
            if (!editMode && !c.visible) continue;
            float cx = c.x * getWidth(), cy = c.y * getHeight();
            float r = radius(c);
            int alpha = Math.round(255f * c.opacity);
            if (editMode) {
                alpha = c.visible ? Math.max(alpha, 140) : Math.max(72, Math.round(alpha * 0.42f));
            }
            boolean joystick = i == TouchButtons.JOYSTICK;
            boolean pressed = !editMode && !joystick && isPressed(i);
            int fillColor = pressed ? Color.rgb(255, 120, 160) : Color.rgb(24, 24, 32);
            fill.setColor(Color.argb(Math.round(alpha * (pressed ? 0.86f : 0.58f)),
                    Color.red(fillColor), Color.green(fillColor), Color.blue(fillColor)));
            canvas.drawCircle(cx, cy, r, fill);
            if (editMode && selectedIndex == i) {
                // TH15 uses 0xFFFFF6D9 and TH10 green here; this port uses
                // sakura pink for the selected-control marker.
                stroke.setColor(0xFFFFB7C5);
                stroke.setStrokeWidth(3f * density);
            } else {
                // Normal border is the same cream for every control.
                stroke.setColor(Color.argb(alpha, 255, 244, 220));
                stroke.setStrokeWidth(1.5f * density);
            }
            canvas.drawCircle(cx, cy, r, stroke);
            if (joystick) {
                // The knob follows the drag (clamped to 0.55 r); the label sits
                // in the knob so it moves with the stick.
                float kx = cx, ky = cy;
                if (!editMode && joyPointer >= 0) {
                    float len = (float) Math.hypot(joyDx, joyDy);
                    float max = r * 0.55f;
                    if (len > max) { kx = cx + joyDx * max / len; ky = cy + joyDy * max / len; }
                    else { kx = cx + joyDx; ky = cy + joyDy; }
                }
                float kr = r * 0.42f;
                fill.setColor(Color.argb(Math.min(255, alpha + 40), 70, 84, 96));
                canvas.drawCircle(kx, ky, kr, fill);
                stroke.setColor(Color.argb(Math.min(255, alpha + 60), 255, 244, 220));
                stroke.setStrokeWidth(1.2f * density);
                canvas.drawCircle(kx, ky, kr, stroke);
                // The joystick is drawn without text (the knob alone shows it).
                continue;
            }
            String label = getContext().getString(TouchButtons.LABEL_RES[i]);
            text.setTextSize(Math.min(16f * density,
                    r * (label.length() > 6 ? 0.39f : label.length() > 4 ? 0.48f : 0.59f)));
            text.setColor(Color.argb(Math.max(180, alpha), 255, 247, 230));
            Paint.FontMetrics fm = text.getFontMetrics();
            canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) * 0.5f, text);
        }
    }
}
