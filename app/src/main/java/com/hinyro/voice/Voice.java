package com.hinyro.voice;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Отвечает голосом и показывает чёрный "островок" сверху. */
final class Voice {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Context app;
    private static TextToSpeech tts;
    private static boolean ready;
    private static String waiting;
    private static TextView island;
    private static final Runnable hide = Voice::hideIsland;
    private static final Runnable resume = () -> ListenService.pause(false);

    static Typeface font(Context c, int weight) {
        try {
            return new Typeface.Builder(c.getAssets(), "manrope.ttf")
                    .setFontVariationSettings("'wght' " + weight).build();
        } catch (Exception e) {
            return Typeface.DEFAULT;
        }
    }

    static void say(Context c, String text) {
        app = c.getApplicationContext();
        showIsland(text);
        if (tts == null) {
            waiting = text;
            tts = new TextToSpeech(app, status -> main.post(() -> init(status)));
        } else if (ready) speak(text);
        else waiting = text;
    }

    private static void init(int status) {
        if (status != TextToSpeech.SUCCESS) { tts = null; return; }
        ready = true;
        tts.setLanguage(new Locale("ru", "RU"));
        chooseVoice();
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) { main.postDelayed(resume, 300); }
            @Override public void onError(String id) { main.post(resume); }
        });
        if (waiting != null) speak(waiting);
        waiting = null;
    }

    private static void speak(String text) {
        // Пока говорим, не слушаем, чтобы не услышать самих себя.
        main.removeCallbacks(resume);
        ListenService.pause(true);
        main.postDelayed(resume, 4000 + text.length() * 120L);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "answer");
    }

    private static List<String> russianVoices() {
        List<String> names = new ArrayList<>();
        try {
            for (android.speech.tts.Voice v : tts.getVoices())
                if ("ru".equals(v.getLocale().getLanguage()))
                    names.add(v.getName());
        } catch (Exception ignored) {}
        Collections.sort(names);
        return names;
    }

    private static SharedPreferences prefs() {
        return app.getSharedPreferences("voice", Context.MODE_PRIVATE);
    }

    private static void chooseVoice() {
        List<String> names = russianVoices();
        String wanted = prefs().getString("name2", null);
        if (wanted == null)
            // Мужские голоса Google; если их нет, просто понижаем тон.
            for (String kind : new String[]{"-rud-network", "-ruf-network", "-rud-", "-ruf-"}) {
                for (String n : names) if (wanted == null && n.contains(kind)) wanted = n;
            }
        boolean found = false;
        for (android.speech.tts.Voice v : voicesSafe())
            if (v.getName().equals(wanted)) { tts.setVoice(v); found = true; }
        tts.setPitch(found ? 1f : 0.85f);
        tts.setSpeechRate(1.08f);
    }

    private static Iterable<android.speech.tts.Voice> voicesSafe() {
        try { return tts.getVoices(); } catch (Exception e) { return Collections.emptyList(); }
    }

    static void nextVoice(Context c) {
        if (!ready) { say(c, "Привет, я Джарвис"); return; }
        List<String> names = russianVoices();
        if (names.isEmpty()) { say(c, "Других голосов нет"); return; }
        String now = tts.getVoice() == null ? "" : tts.getVoice().getName();
        int i = (names.indexOf(now) + 1) % names.size();
        prefs().edit().putString("name2", names.get(i)).apply();
        chooseVoice();
        say(c, "Голос номер " + (i + 1) + ". Я Джарвис");
    }

    private static void showIsland(String text) {
        if (!Settings.canDrawOverlays(app)) return;
        WindowManager wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
        float dp = app.getResources().getDisplayMetrics().density;
        main.removeCallbacks(hide);
        if (island == null) {
            island = new TextView(app);
            island.setTextColor(Color.WHITE);
            island.setTextSize(15);
            island.setTypeface(font(app, 600));
            island.setGravity(Gravity.CENTER);
            island.setMaxLines(6);
            island.setEllipsize(android.text.TextUtils.TruncateAt.END);
            island.setPadding((int) (22 * dp), (int) (13 * dp), (int) (22 * dp), (int) (13 * dp));
            island.setMaxWidth((int) (320 * dp));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.BLACK);
            bg.setCornerRadius(30 * dp);
            bg.setStroke((int) dp, 0x44FFFFFF);
            island.setBackground(bg);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-2, -2,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = (int) (12 * dp);
            wm.addView(island, lp);
            island.setScaleX(0.3f);
            island.setScaleY(0.6f);
            island.animate().scaleX(1).scaleY(1).setDuration(350)
                    .setInterpolator(new OvershootInterpolator());
        }
        island.animate().alpha(1).setDuration(100);
        island.setText("●  " + text);
        main.postDelayed(hide, 3000 + text.length() * 60L);
    }

    private static void hideIsland() {
        if (island == null) return;
        TextView v = island;
        island = null;
        v.animate().scaleX(0.3f).alpha(0).setDuration(250).withEndAction(() ->
                ((WindowManager) app.getSystemService(Context.WINDOW_SERVICE)).removeView(v));
    }
}
