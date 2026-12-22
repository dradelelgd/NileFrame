package com.nileframe.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.io.File;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** NileFrame (صورنا) — pick photos from Google Photos with a QR code, show them as the TV screensaver. */
public class MainActivity extends Activity {

    static final String VERSION = "1.1";

    final Handler ui = new Handler(Looper.getMainLooper());
    Google g;
    TextView status, title2, msg, code;
    ImageView qr;
    LinearLayout menu, panel;
    volatile boolean cancel;
    Thread worker;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        g = new Google(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(0xFF15161A);
        root.setPadding(dp(56), dp(40), dp(56), dp(40));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // ---- right side: title + buttons ----
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        root.addView(left, new LinearLayout.LayoutParams(0, -1, 1f));

        TextView t = tv(34, true, Color.WHITE);
        t.setText("صورنا  NileFrame");
        left.addView(t);
        TextView v = tv(13, false, 0xFF8A8A92);
        v.setText("الإصدار " + VERSION + " · حافظة شاشة من صور جوجل فوتوز");
        left.addView(v);
        status = tv(20, false, 0xFFE5C07B);
        status.setPadding(0, dp(18), 0, dp(18));
        left.addView(status);

        menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        left.addView(menu);
        button("📷  اختار صور من جوجل فوتوز", this::pick);
        button("▶  اعرض الصور دلوقتي", () -> startActivity(new Intent(this, SlideActivity.class)));
        button("🖼  خلّي صورنا حافظة الشاشة", this::openDreamSettings);
        button("🗑  امسح كل الصور من الجهاز", this::askClear);
        button("🚪  خروج من حساب جوجل", () -> { g.signOut(); refresh(); toastMsg("اتعمل خروج من الحساب"); });

        // ---- left side: QR panel ----
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable pb = new GradientDrawable();
        pb.setCornerRadius(dp(18));
        pb.setColor(0xFF22232A);
        panel.setBackground(pb);
        panel.setPadding(dp(28), dp(24), dp(28), dp(24));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(440), -1);
        pl.setMarginStart(dp(40));
        root.addView(panel, pl);

        title2 = tv(22, true, Color.WHITE);
        title2.setGravity(Gravity.CENTER);
        panel.addView(title2);
        qr = new ImageView(this);
        LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(dp(250), dp(250));
        ql.topMargin = dp(16);
        panel.addView(qr, ql);
        code = tv(34, true, 0xFFE5C07B);
        code.setGravity(Gravity.CENTER);
        code.setLetterSpacing(0.12f);
        code.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        panel.addView(code);
        msg = tv(17, false, 0xFFCFCFD6);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(0, dp(10), 0, 0);
        panel.addView(msg);

        setContentView(root);
        refresh();
        idlePanel();
        menu.getChildAt(0).requestFocus();
    }

    // ---------------- UI helpers ----------------
    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    TextView tv(int sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return t;
    }

    void button(String label, Runnable r) {
        TextView b = tv(20, false, Color.WHITE);
        b.setText(label);
        b.setFocusable(true);
        b.setClickable(true);
        b.setPadding(dp(22), dp(14), dp(22), dp(14));
        GradientDrawable on = new GradientDrawable();
        on.setCornerRadius(dp(12));
        on.setColor(0x33FFFFFF);
        on.setStroke(dp(4), Color.WHITE);            // white frame on the focused button
        GradientDrawable off = new GradientDrawable();
        off.setCornerRadius(dp(12));
        off.setColor(0xFF24252C);
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, on);
        sl.addState(new int[]{android.R.attr.state_pressed}, on);
        sl.addState(new int[]{}, off);
        b.setBackground(sl);
        b.setOnClickListener(x -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        menu.addView(b, lp);
    }

    void refresh() {
        int n = SlideView.photos(this).size();
        status.setText(n == 0 ? "مفيش صور على الجهاز لسه" : "عندك " + n + " صورة على الجهاز"
                + (g.signedIn() ? "  ·  متوصّل بجوجل ✓" : ""));
    }

    void idlePanel() {
        title2.setText("إزاي تختار الصور؟");
        qr.setImageDrawable(null);
        qr.setVisibility(View.GONE);
        code.setText("");
        msg.setText("1. دوس «اختار صور من جوجل فوتوز»\n2. صوّر الـ QR بالموبايل\n3. اختار الصور أو الألبوم ودوس Done\n\nالصور بتتنزّل على الشيلد، فالحافظة بتشتغل حتى من غير نت.");
    }

    void panel(String title, String qrText, String bigCode, String text) {
        ui.post(() -> {
            title2.setText(title);
            if (qrText != null) { qr.setImageBitmap(qrBitmap(qrText, dp(250))); qr.setVisibility(View.VISIBLE); }
            else { qr.setImageDrawable(null); qr.setVisibility(View.GONE); }
            code.setText(bigCode == null ? "" : bigCode);
            msg.setText(text);
        });
    }

    void toastMsg(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show(); }

    static Bitmap qrBitmap(String text, int size) {
        try {
            Map<EncodeHintType, Object> h = new EnumMap<>(EncodeHintType.class);
            h.put(EncodeHintType.MARGIN, 2);
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, h);
            int[] px = new int[size * size];
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++)
                px[y * size + x] = m.get(x, y) ? Color.BLACK : Color.WHITE;
            return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------- actions ----------------
    void openDreamSettings() {
        try { startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS)); }
        catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) { }
            toastMsg("ادخل Device Preferences ← Screen saver واختار NileFrame");
        }
    }

    void askClear() {
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("تمسح كل الصور من الشيلد؟")
                .setMessage("الصور هتتمسح من الشيلد بس، وهتفضل زي ما هي في جوجل فوتوز.")
                .setPositiveButton("امسح", (d, w) -> {
                    File[] a = SlideView.dir(this).listFiles();
                    if (a != null) for (File f : a) f.delete();
                    refresh();
                })
                .setNegativeButton("لأ", null).show();
    }

    void pick() {
        if (worker != null && worker.isAlive()) return;
        if (!g.configured()) {
            panel("ناقص إعداد جوجل", null, null,
                    "ملف google-client.txt مش موجود أو ناقص.\nاعمل خطوات «إعداد جوجل» اللي في README، وبعدين ابني البرنامج تاني.");
            return;
        }
        cancel = false;
        worker = new Thread(this::pickFlow);
        worker.start();
    }

    void pickFlow() {
        try {
            // 1) sign in once (QR → google.com/device)
            if (!g.signedIn()) {
                Google.DeviceCode d = g.startSignIn();
                panel("الخطوة 1: سجّل دخول جوجل", d.url, d.userCode,
                        "صوّر الـ QR بالموبايل (أو افتح " + d.url.replace("https://", "") + ")\nواكتب الكود ده، واختار حسابك ووافق.");
                while (!cancel) {
                    Thread.sleep(d.interval * 1000L);
                    if (System.currentTimeMillis() > d.expiresAt) throw new Exception("expired_token");
                    if (g.pollSignIn(d)) break;
                }
                if (cancel) return;
                ui.post(this::refresh);
            }
            // 2) picker session (QR → Google Photos)
            Google.Session s = g.createSession();
            panel("الخطوة 2: اختار الصور", s.pickerUri, null,
                    "صوّر الـ QR ده بالموبايل،\nواختار الصور أو الألبوم اللي عايزه، وبعدين دوس Done.");
            long until = System.currentTimeMillis() + 30 * 60 * 1000L;
            while (!cancel && !s.done) {
                Thread.sleep(s.pollMs);
                if (System.currentTimeMillis() > until) throw new Exception("انتهى الوقت، جرّب تاني");
                g.pollSession(s);
            }
            if (cancel) { g.deleteSession(s); return; }
            // 3) download TV-sized copies
            List<Google.Item> items = g.listItems(s);
            File dir = SlideView.dir(this);
            int ok = 0, done = 0, total = 0;
            for (Google.Item it : items) if (it.photo) total++;
            for (Google.Item it : items) {
                if (cancel) break;
                if (!it.photo) continue;
                done++;
                final int fd = done, ft = total;
                panel("بنزّل الصور…", null, fd + " / " + ft, "سيب الشاشة دي مفتوحة لحد ما يخلص.");
                if (g.download(it, dir)) ok++;
            }
            g.deleteSession(s);
            final int fok = ok, fskip = items.size() - total;
            panel("تمام ✓", null, null, "اتنزّل " + fok + " صورة."
                    + (fskip > 0 ? "\n(الفيديوهات اتسابت: " + fskip + ")" : "")
                    + "\nدوس «اعرض الصور دلوقتي» عشان تشوفهم.");
            ui.post(this::refresh);
        } catch (Exception e) {
            String m = String.valueOf(e.getMessage());
            String hint = m.contains("access_denied") ? "انت رفضت الإذن من الموبايل."
                    : m.contains("expired") ? "الكود خلص وقته، جرّب تاني."
                    : m.contains("invalid_client") ? "بيانات google-client.txt غلط (راجع الـ Client ID والـ Secret).\n" + m
                    : m.contains("unauthorized_client") || m.contains("invalid_scope") || m.contains("restricted_client")
                        ? "جوجل لسه مافعّلتش الإعداد أو رافضاه:\n" + m + "\n(جوجل بتقول الإعدادات ممكن تاخد من 5 دقايق لكام ساعة)"
                    : m.contains("not_signed_in") || m.contains("invalid_grant") ? "محتاج تسجّل دخول جوجل تاني."
                    : (m.contains("Unable to resolve") || m.contains("timeout")) ? "مفيش نت أو النت ضعيف."
                    : m;
            panel("حصلت مشكلة", null, null, hint + "\n\nدوس «اختار صور» تاني.");
            ui.post(this::refresh);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (keyCode == KeyEvent.KEYCODE_BACK && worker != null && worker.isAlive()) {
            cancel = true;
            idlePanel();
            return true;
        }
        return super.onKeyDown(keyCode, e);
    }

    @Override
    protected void onResume() { super.onResume(); refresh(); }

    @Override
    protected void onDestroy() { cancel = true; super.onDestroy(); }
}
