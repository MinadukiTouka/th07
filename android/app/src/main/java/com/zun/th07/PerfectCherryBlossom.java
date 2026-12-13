package com.zun.th07;

import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.RelativeLayout;

import org.libsdl.app.SDLActivity;

/**
 * The game surface: SDLActivity + a small round Esc overlay.
 *
 * TH10-style: the button sits in the top corner of the dominant hand
 * (right-handed: top-left, left-handed: top-right) and sends Escape, which
 * pauses during play and goes back in menus. Four fingers still work.
 */
public class PerfectCherryBlossom extends SDLActivity {
    private static final String PREFS = "port";
    private static final String KEY_LEFT_HANDED = "left_handed";

    private Button escButton;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        addEscOverlay();
    }

    @Override
    protected void onResume() {
        super.onResume();
        placeEscOverlay();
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

        escButton.setOnClickListener(v -> tapEsc());
        mLayout.addView(escButton, overlayParams());
        escButton.bringToFront();
    }

    private void placeEscOverlay() {
        if (escButton == null) {
            return;
        }
        escButton.setLayoutParams(overlayParams());
        escButton.bringToFront();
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
