package com.hinyro.voice;

import android.Manifest;
import android.app.Activity;
import android.widget.ScrollView;
import android.widget.FrameLayout;
import android.view.View;
import android.view.MotionEvent;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Color;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final int SPEECH = 1, PERMS = 2, BACKGROUND = 3;
    private TextView status;
    private String pendingCall;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(28), dp(48), dp(28), dp(28));

        root.addView(text("Джарвис", 40, 800, Color.WHITE));
        root.addView(text("голосовой помощник", 15, 400, 0xFF8E8E93));

        status = text("Скажите, например:\n\nзапусти телеграм\nпозвони маме\nсколько времени\n"
                + "сделай громче\nтаймер на 10 минут", 18, 500, Color.WHITE);
        status.setPadding(dp(20), dp(24), dp(20), dp(24));
        status.setBackground(round(0xCC1C1C1E, 0));
        LinearLayout.LayoutParams card = new LinearLayout.LayoutParams(-1, -2);
        card.topMargin = dp(28);
        root.addView(status, card);

        root.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        button(root, "Говорить", true, v -> listen());
        button(root, "Включить фоновый режим", false, v -> startBackground());
        button(root, "Выключить фоновый режим", false, v -> {
            stopService(new Intent(this, ListenService.class));
            say("Фоновый режим выключен");
        });
        button(root, "Сменить голос", false, v -> Voice.nextVoice(this));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        frame.addView(new SnowView(this));
        frame.addView(scroll);
        setContentView(frame);
        if (state == null) handle(getIntent());
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private TextView text(String value, int size, int weight, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Voice.font(this, weight));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private GradientDrawable round(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(22));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private void button(LinearLayout root, String label, boolean primary, View.OnClickListener action) {
        TextView b = text(label, primary ? 20 : 16, 700, primary ? Color.BLACK : Color.WHITE);
        b.setBackground(round(primary ? Color.WHITE : 0xCC000000, primary ? 0 : 0x66FFFFFF));
        b.setOnClickListener(action);
        b.setOnTouchListener((v, e) -> {
            boolean down = e.getAction() == MotionEvent.ACTION_DOWN
                    || e.getAction() == MotionEvent.ACTION_MOVE;
            v.animate().scaleX(down ? 0.96f : 1).scaleY(down ? 0.96f : 1).setDuration(100);
            return false;
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(primary ? 62 : 52));
        lp.topMargin = dp(12);
        root.addView(b, lp);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handle(intent);
    }

    /** Команда, услышанная в фоне. */
    private void handle(Intent intent) {
        String command = intent.getStringExtra("command");
        if (command == null) return;
        intent.removeExtra("command");
        run(command);
    }

    private void startBackground() {
        List<String> need = new ArrayList<>();
        need.add(Manifest.permission.RECORD_AUDIO);
        need.add(Manifest.permission.CALL_PHONE);
        need.add(Manifest.permission.READ_CONTACTS);
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS);
        need.removeIf(p -> checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED);
        if (!need.isEmpty()) {
            boolean mic = need.contains(Manifest.permission.RECORD_AUDIO);
            requestPermissions(need.toArray(new String[0]), BACKGROUND);
            if (mic) return;
        }
        if (!Settings.canDrawOverlays(this)) {
            say("Разреши «Поверх других приложений», вернись и нажми кнопку ещё раз.");
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        startForegroundService(new Intent(this, ListenService.class));
        say("Фоновый режим включён.\nСкажи: «Джарвис, запусти телеграм».");
    }

    private void listen() {
        ListenService.pause(true);
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU");
        try {
            startActivityForResult(i, SPEECH);
        } catch (ActivityNotFoundException e) {
            ListenService.pause(false);
            status.setText("Нет распознавания речи. Установи приложение Google из Play Market.");
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        ListenService.pause(false);
        if (code != SPEECH || result != RESULT_OK || data == null) return;
        ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (r != null && !r.isEmpty()) run(r.get(0));
    }

    private void run(String spoken) {
        String s = Text.norm(spoken);
        status.setText("Ты сказал: " + spoken);
        try {
            String answer = Quick.run(this, s);
            if (answer != null) say(answer);
            else if (s.contains("таймер")) timer(s);
            else if (s.contains("будильник")) alarm(s);
            else if (s.startsWith("позвони ") || s.startsWith("набери "))
                call(s.substring(s.indexOf(' ') + 1));
            else if (s.startsWith("запусти ") || s.startsWith("открой ") || s.startsWith("включи "))
                openApp(s.substring(s.indexOf(' ') + 1));
            else say("Не понял команду: " + spoken);
        } catch (Exception e) {
            say("Не получилось: " + e.getMessage());
        }
    }

    private void say(String msg) {
        status.setText(msg);
        Voice.say(this, msg);
    }

    private void timer(String spoken) {
        Matcher m = Pattern.compile("\\d+").matcher(Text.numbers(spoken));
        int n = m.find() ? Integer.parseInt(m.group()) : 1;
        int seconds = spoken.contains("секунд") ? n : spoken.contains("час") ? n * 3600 : n * 60;
        startActivity(new Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true));
        say("Таймер запущен");
    }

    private void alarm(String spoken) {
        String s = Text.numbers(spoken).replaceAll(" (часов|часа|час)(?= |$)", "");
        Matcher m = Pattern.compile("(\\d{1,2})(?:[: ](\\d{2}))?").matcher(s);
        if (!m.find()) { say("Скажи время, например: будильник на 7:30"); return; }
        int h = Integer.parseInt(m.group(1));
        int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if ((s.contains("вечера") || s.contains("дня")) && h < 12) h += 12;
        if (h > 23 || min > 59) { say("Не понял время"); return; }
        startActivity(new Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, h)
                .putExtra(AlarmClock.EXTRA_MINUTES, min));
        say(String.format("Будильник на %d:%02d", h, min));
    }

    private void openApp(String name) {
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager pm = getPackageManager();
        String alias = Text.alias(name);
        ResolveInfo best = null;
        int bestScore = 0;
        for (ResolveInfo app : pm.queryIntentActivities(main, 0)) {
            String label = Text.norm(app.loadLabel(pm).toString());
            int score = Math.max(Text.score(name, label), Text.score(Text.translit(name), label));
            if (alias != null) score = Math.max(score, Text.score(alias, label));
            if (score > bestScore) { best = app; bestScore = score; }
        }
        if (best == null) { say("Не нашёл приложение: " + name); return; }
        say("Открываю " + best.loadLabel(pm));
        startActivity(pm.getLaunchIntentForPackage(best.activityInfo.packageName));
    }

    private void call(String who) {
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            pendingCall = who;
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE,
                    Manifest.permission.READ_CONTACTS}, PERMS);
            return;
        }
        String digits = Text.numbers(who).replaceAll("[ :]", "");
        if (digits.matches("\\d{3,}")) { confirm(who, digits); return; }

        Map<String, String> exact = new LinkedHashMap<>(), partial = new LinkedHashMap<>();
        try (Cursor c = getContentResolver().query(Phone.CONTENT_URI,
                new String[]{Phone.DISPLAY_NAME, Phone.NUMBER}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String name = c.getString(0), number = c.getString(1);
                if (name == null || number == null) continue;
                int score = Text.score(who, name);
                String key = name + "\n" + number.replaceAll("[ ()-]", "");
                if (score == 2) exact.put(key, number);
                else if (score == 1) partial.put(key, number);
            }
        }
        Map<String, String> found = exact.isEmpty() ? partial : exact;
        if (found.isEmpty()) { say("Нет такого контакта: " + who); return; }
        List<String> keys = new ArrayList<>(found.keySet());
        if (keys.size() == 1) confirm(keys.get(0), found.get(keys.get(0)));
        else new AlertDialog.Builder(this).setTitle("Кому звонить?")
                .setItems(keys.toArray(new String[0]), (d, i) -> dial(found.get(keys.get(i))))
                .show();
    }

    /** Спрашиваем перед звонком: распознавание может ошибиться. */
    private void confirm(String label, String number) {
        new AlertDialog.Builder(this).setTitle("Позвонить?").setMessage(label)
                .setPositiveButton("Позвонить", (d, i) -> dial(number))
                .setNegativeButton("Отмена", null).show();
    }

    private void dial(String number) {
        say("Звоню");
        startActivity(new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)));
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        boolean ok = results.length > 0;
        for (int r : results) ok &= r == PackageManager.PERMISSION_GRANTED;
        if (code == BACKGROUND) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                startBackground();
            else say("Без микрофона фоновый режим не работает.");
            return;
        }
        if (code == PERMS && ok && pendingCall != null) call(pendingCall);
        else say("Без разрешений звонить не смогу. Включи их в настройках приложения.");
        pendingCall = null;
    }
}
