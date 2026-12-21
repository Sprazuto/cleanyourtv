package io.github.shiruiliu.floatingclock;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * The tile and the card on cleanyourtv's Home: starts the floating clock at once until any key.
 * Hold OK (or press MENU) for the settings screen — the settings activity is not a launcher
 * entry of its own, so the app shows one tile, not two.
 */
public class FloatingClockActivity extends Activity {

    private FloatingClockView clock;

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE);
        clock = new FloatingClockView(this);
        setContentView(clock);
    }

    @Override
    protected void onResume() {
        super.onResume();
        clock.start();
    }

    @Override
    protected void onPause() {
        clock.stop();
        super.onPause();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_MENU) {
            if (event.getAction() == KeyEvent.ACTION_UP) openSettings();
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.isLongPress()) {
                    openSettings();
                    return true;
                }
                event.startTracking();
            } else if (event.getAction() == KeyEvent.ACTION_UP && !event.isLongPress()) {
                finish();
            }
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_UP) finish();
        return true;
    }

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        finish();
        return true;
    }
}
