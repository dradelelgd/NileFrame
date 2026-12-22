package com.nileframe.tv;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;

/** "Show now" — the same slideshow as the screensaver; any button closes it. */
public class SlideActivity extends Activity {
    SlideView v;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        v = new SlideView(this);
        setContentView(v);
    }

    @Override protected void onResume() { super.onResume(); v.start(); }
    @Override protected void onPause() { v.stop(); super.onPause(); }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_UP) finish();
        return true;
    }
}
