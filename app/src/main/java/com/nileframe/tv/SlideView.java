package com.nileframe.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Full-screen photo slideshow with cross-fade, slow zoom and a small clock. NileFrame v1 */
public class SlideView extends FrameLayout {

    static final long SHOW_MS = 12000;

    final ImageView[] img = new ImageView[2];
    final Bitmap[] bmp = new Bitmap[2];
    int front = 0, idx = 0;
    final List<File> files = new ArrayList<>();
    final Handler h = new Handler(Looper.getMainLooper());
    final TextView clock, date, empty;
    boolean running;

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "photos");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static List<File> photos(Context c) {
        File[] a = dir(c).listFiles((d, n) -> n.endsWith(".jpg"));
        List<File> l = new ArrayList<>();
        if (a != null) l.addAll(Arrays.asList(a));
        return l;
    }

    public SlideView(Context c) {
        super(c);
        setBackgroundColor(Color.BLACK);
        for (int i = 0; i < 2; i++) {
            img[i] = new ImageView(c);
            img[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
            img[i].setAlpha(0f);
            addView(img[i], new LayoutParams(-1, -1));
        }
        // soft dark band so the clock is readable on bright photos
        android.view.View shade = new android.view.View(c);
        shade.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x99000000, 0x00000000}));
        addView(shade, new LayoutParams(-1, dp(170), Gravity.BOTTOM));

        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.END);
        clock = text(c, 54, true);
        date = text(c, 18, false);
        box.addView(clock);
        box.addView(date);
        LayoutParams bl = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        bl.setMargins(0, 0, dp(48), dp(36));
        addView(box, bl);

        empty = text(c, 24, false);
        empty.setGravity(Gravity.CENTER);
        empty.setText("مفيش صور لسه\nافتح برنامج NileFrame واختار صور من جوجل فوتوز");
        addView(empty, new LayoutParams(-1, -1));
    }

    TextView text(Context c, int sp, boolean bold) {
        TextView t = new TextView(c);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(Typeface.create("sans-serif-light", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setShadowLayer(8, 0, 2, 0xCC000000);
        return t;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    public void start() {
        if (running) return;
        running = true;
        files.clear();
        files.addAll(photos(getContext()));
        Collections.shuffle(files);
        empty.setVisibility(files.isEmpty() ? VISIBLE : GONE);
        tickClock();
        if (!files.isEmpty()) next();
    }

    public void stop() {
        running = false;
        h.removeCallbacksAndMessages(null);
        for (int i = 0; i < 2; i++) {
            img[i].animate().cancel();
            img[i].setImageDrawable(null);
            if (bmp[i] != null) { bmp[i].recycle(); bmp[i] = null; }
        }
    }

    void tickClock() {
        if (!running) return;
        Date now = new Date();
        clock.setText(new SimpleDateFormat("h:mm", new Locale("ar")).format(now));
        date.setText(new SimpleDateFormat("EEEE d MMMM", new Locale("ar")).format(now));
        h.postDelayed(this::tickClock, 20000);
    }

    void next() {
        if (!running || files.isEmpty()) return;
        File f = files.get(idx % files.size());
        idx++;
        if (idx % files.size() == 0) Collections.shuffle(files);
        new Thread(() -> {
            Bitmap b = load(f);
            h.post(() -> show(b));
        }).start();
    }

    void show(Bitmap b) {
        if (!running) { if (b != null) b.recycle(); return; }
        if (b == null) { h.postDelayed(this::next, 500); return; }
        int back = 1 - front;
        ImageView v = img[back];
        if (bmp[back] != null) { v.setImageDrawable(null); bmp[back].recycle(); }
        bmp[back] = b;
        v.setImageBitmap(b);
        v.setScaleX(1.0f); v.setScaleY(1.0f);
        v.animate().alpha(1f).setDuration(1500).start();
        v.animate().scaleX(1.08f).scaleY(1.08f).setDuration(SHOW_MS + 1500).start();
        img[front].animate().alpha(0f).setDuration(1500).start();
        front = back;
        h.postDelayed(this::next, SHOW_MS);
    }

    Bitmap load(File f) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int w = Math.max(1, getWidth()), hh = Math.max(1, getHeight());
            if (w < 100) { w = 1920; hh = 1080; }
            int s = 1;
            while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= hh) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (Throwable t) {
            return null;
        }
    }
}
