package com.nileframe.tv;

import android.service.dreams.DreamService;

/** The screensaver itself. NileFrame v1 */
public class PhotoDream extends DreamService {
    SlideView v;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        v = new SlideView(this);
        setContentView(v);
    }

    @Override
    public void onDreamingStarted() { super.onDreamingStarted(); v.start(); }

    @Override
    public void onDreamingStopped() { v.stop(); super.onDreamingStopped(); }
}
