package com.hinyro.voice;

import android.Manifest;
import android.app.Activity;
import android.widget.ScrollView;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.view.View;
import android.view.MotionEvent;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Color;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.ComponentName;
import android.appwidget.AppWidgetManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Context;
import android.provider.AlarmClock;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final int SPEECH = 1, PERMS = 2, BACKGROUND = 3;
    private TextView status;
    private String pendingCommand;
    private static String lastNumber;
    private static long lastChat;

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
        button(root, "Добавить часы на экран", false, v -> {
            AppWidgetManager widgets = AppWidgetManager.getInstance(this);
            if (widgets.isRequestPinAppWidgetSupported())
                widgets.requestPinAppWidget(new ComponentName(this, ClockWidget.class), null, null);
            else say("Добавьте вручную: удерживайте пустое место на экране и выберите виджеты");
        });
        button(root, "Сменить голос", false, v -> Voice.nextVoice(this));
        button(root, "Ключ ИИ", false, v -> askKey());
        button(root, "Мой плейлист", false, v -> askPlaylist());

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

    private void askKey() {
        EditText input = new EditText(this);
        input.setHint("Вставьте ключ");
        input.setText(Ai.prefs(this).getString("key", ""));
        new AlertDialog.Builder(this).setTitle("Ключ Gemini").setView(input)
                .setPositiveButton("Сохранить", (d, i) -> {
                    Ai.prefs(this).edit().putString("key", input.getText().toString().trim()).apply();
                    say("Ключ сохранён. Спросите меня о чём-нибудь");
                })
                .setNeutralButton("Получить ключ", (d, i) -> startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://aistudio.google.com/apikey"))))
                .setNegativeButton("Отмена", null).show();
    }

    private void askPlaylist() {
        EditText input = new EditText(this);
        input.setHint("Ссылка на плейлист SoundCloud");
        input.setText(Ai.prefs(this).getString("playlist", ""));
        new AlertDialog.Builder(this).setTitle("Мой плейлист").setView(input)
                .setPositiveButton("Сохранить", (d, i) -> {
                    Matcher m = Pattern.compile("https://\\S+").matcher(input.getText().toString());
                    if (!m.find()) { say("Это не похоже на ссылку"); return; }
                    Ai.prefs(this).edit().putString("playlist", m.group()).apply();
                    say("Плейлист сохранён");
                })
                .setNeutralButton("Автозапуск", (d, i) -> {
                    say("Найдите Джарвис в списке и включите");
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                })
                .setNegativeButton("Отмена", null).show();
    }

    /** Открывает плейлист и через несколько секунд нажимает "играть", как кнопка на наушниках. */
    private void playlist() {
        String link = Ai.prefs(this).getString("playlist", "");
        if (link.isEmpty()) { say("Сначала добавьте ссылку кнопкой «Мой плейлист»"); return; }
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(link))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        boolean canPress = PlayService.enabled();
        say(canPress ? "Включаю плейлист" : "Открываю плейлист. Чтобы я сам нажимал играть, включите это в плейлисте");
        try {
            startActivity(new Intent(view).setPackage("com.soundcloud.android"));
        } catch (ActivityNotFoundException e) {
            startActivity(view);
        }
        Context app = getApplicationContext();
        if (canPress) PlayService.pressPlay();
        else new Handler(Looper.getMainLooper()).postDelayed(() -> Quick.play(app), 5000);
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
        if (intent.getBooleanExtra("listen", false)) {
            intent.removeExtra("listen");
            listen();
            return;
        }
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
        need.add(Manifest.permission.ANSWER_PHONE_CALLS);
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
        run(spoken, true);
    }

    private void reply(String answer) {
        if (answer.startsWith("КОМАНДА:")) run(answer.substring(8).trim(), false);
        else say(answer);
    }

    private void run(String spoken, boolean askAi) {
        String s = Text.clean(Text.norm(spoken));
        status.setText("Ты сказал: " + spoken);
        try {
            String answer = Quick.run(this, s);
            if (answer != null) say(answer);
            else if (s.matches("(закрой|сверни|выйди)( .*)?")) minimize();
            else if (Text.isMessage(s)) chat(s);
            else if (Text.isPlaylist(s)) playlist();
            else if (Text.isTikTok(s)) tiktok(s);
            else if (s.contains("таймер")) timer(s);
            else if (s.contains("будильник")) alarm(s);
            else if (s.startsWith("позвони ") || s.startsWith("набери "))
                call(s.substring(s.indexOf(' ') + 1));
            else if (s.startsWith("запусти ") || s.startsWith("открой ") || s.startsWith("включи "))
                openApp(s.substring(s.indexOf(' ') + 1));
            else if (askAi) Ai.ask(this, spoken, this::reply);
            else say("Пока так не умею");
        } catch (Exception e) {
            say("Не получилось: " + e.getMessage());
        }
    }

    private void say(String msg) {
        status.setText(msg);
        Voice.say(this, msg);
    }

    /** Закрывать чужие приложения Android не даёт, можно только уйти на главный экран. */
    private void minimize() {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        say("Свернул. Полностью закрыть приложение мне не разрешает Андроид");
    }

    private void timer(String spoken) {
        if (spoken.matches("(выключи|отмени|убери|останови) .*")) {
            say("Отменить таймер я не могу, сделайте это в часах");
            return;
        }
        startActivity(new Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, Text.seconds(spoken))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true));
        say("Таймер запущен");
    }

    private void alarm(String spoken) {
        if (spoken.matches("(выключи|отмени|убери|удали) .*")) {
            say("Отменить будильник я не могу, сделайте это в часах");
            return;
        }
        int[] time = Text.time(spoken);
        if (time == null) { say("Скажите время, например: будильник на полвосьмого"); return; }
        startActivity(new Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, time[0])
                .putExtra(AlarmClock.EXTRA_MINUTES, time[1]));
        say(String.format("Будильник на %d:%02d", time[0], time[1]));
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
        if (best == null) {
            double closest = 0.7;
            for (ResolveInfo app : pm.queryIntentActivities(main, 0)) {
                double likeness = Text.similar(name, app.loadLabel(pm).toString());
                if (likeness > closest) { best = app; closest = likeness; }
            }
        }
        if (best == null) { say("Не нашёл приложение: " + name); return; }
        say("Открываю " + best.loadLabel(pm));
        startActivity(pm.getLaunchIntentForPackage(best.activityInfo.packageName));
    }

    private boolean allowed(String command) {
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
            return true;
        pendingCommand = command;
        requestPermissions(new String[]{Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_CONTACTS}, PERMS);
        return false;
    }

    private Map<String, String> contacts(String who) {
        Map<String, String> exact = new LinkedHashMap<>(), partial = new LinkedHashMap<>();
        try (Cursor c = getContentResolver().query(Phone.CONTENT_URI,
                new String[]{Phone.DISPLAY_NAME, Phone.NUMBER}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String name = c.getString(0), number = c.getString(1);
                if (name == null || number == null) continue;
                int score = Text.score(who, name);
                // Один номер в разных форматах считаем одним.
                String key = name + "\n" + international(number);
                if (score == 2) exact.put(key, number);
                else if (score == 1) partial.put(key, number);
            }
        }
        return exact.isEmpty() ? partial : exact;
    }

    private void choose(String title, Map<String, String> found, Consumer<String> action) {
        List<String> keys = new ArrayList<>(found.keySet());
        new AlertDialog.Builder(this).setTitle(title)
                .setItems(keys.toArray(new String[0]), (d, i) -> action.accept(found.get(keys.get(i))))
                .show();
    }

    private void call(String who) {
        if (!allowed("позвони " + who)) return;
        String digits = Text.numbers(who).replaceAll("[ :]", "");
        if (digits.matches("\\d{3,}")) { confirm(who, digits); return; }
        Map<String, String> found = contacts(who);
        if (found.isEmpty()) say("Нет такого контакта: " + who);
        else if (found.size() == 1) {
            String key = found.keySet().iterator().next();
            confirm(key, found.get(key));
        } else choose("Кому звонить?", found, this::dial);
    }

    /** Открывает чат в Telegram и подставляет текст. Отправить нужно самому. */
    private void chat(String s) {
        if (!allowed(s)) return;
        String[] words = Text.telegram(s).split(" ");
        for (int n = Math.min(3, words.length); n > 0; n--) {
            String who = String.join(" ", Arrays.copyOfRange(words, 0, n));
            Map<String, String> found = contacts(who);
            if (found.isEmpty()) continue;
            String message = Text.message(String.join(" ", Arrays.copyOfRange(words, n, words.length)));
            Map<String, String> unique = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : found.entrySet())
                unique.put(e.getKey(), international(e.getValue()));
            if (new java.util.HashSet<>(unique.values()).size() == 1)
                telegram(unique.values().iterator().next(), message);
            else choose("Кому написать?", unique, number -> telegram(number, message));
            return;
        }
        String text = Text.message(Text.telegram(s));
        if (s.matches("(напиши|отправь) .*") && !text.isEmpty()) {
            // Без имени: пишем в последний открытый чат.
            if (lastNumber != null && System.currentTimeMillis() - lastChat < 180000) {
                telegram(lastNumber, text);
                return;
            }
            if (s.contains("телеграм")) { share(text); return; }
        }
        // "Напиши стих про зиму" - это просьба к ИИ, а не сообщение.
        if (s.startsWith("напиши ") && !s.contains("телеграм")) Ai.ask(this, s, this::reply);
        else say("Не нашёл контакт. Скажите, например: напиши маме в телеграм привет");
    }

    private static String international(String number) {
        String d = number.replaceAll("\\D", "");
        if (d.length() == 10 && d.startsWith("0")) return "38" + d;
        if (d.length() == 11 && d.startsWith("8")) return "7" + d.substring(1);
        return d;
    }

    private void telegram(String number, String message) {
        lastNumber = number;
        lastChat = System.currentTimeMillis();
        if (!message.isEmpty()) copy(message);
        String link = "tg://resolve?phone=" + number
                + (message.isEmpty() ? "" : "&text=" + Uri.encode(message));
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            say(message.isEmpty() ? "Открываю чат"
                    : "Нажмите отправить. Если поле пустое, вставьте текст");
        } catch (ActivityNotFoundException e) {
            say("Телеграм не установлен");
        }
    }

    private void copy(String message) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("Джарвис", message));
    }

    /** Получателя не знаем: Telegram сам предложит выбрать чат. */
    private void share(String message) {
        copy(message);
        try {
            startActivity(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .setPackage("org.telegram.messenger").putExtra(Intent.EXTRA_TEXT, message)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            say("Выберите чат");
        } catch (ActivityNotFoundException e) {
            say("Текст скопирован, вставьте его в чат");
        }
    }

    private void tiktok(String s) {
        String query = s.replaceAll("(^| )(открой|запусти|включи|найди|напиши|отправь)(?= |$)", "")
                .replaceAll("(^| )(в |во )?(тикток[еу]?|тик ток[еу]?)(?= |$)", "").trim();
        if (s.startsWith("напиши") || s.startsWith("отправь")) {
            say("Писать в тикток другие приложения не могут. Открываю тикток");
            query = "";
        } else if (query.isEmpty()) { openApp("тикток"); return; }
        else say("Ищу в тикток: " + query);
        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(query.isEmpty()
                ? "https://www.tiktok.com/" : "https://www.tiktok.com/search?q=" + Uri.encode(query)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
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
        if (code == PERMS && ok && pendingCommand != null) run(pendingCommand);
        else say("Без разрешений звонить не смогу. Включи их в настройках приложения.");
        pendingCommand = null;
    }
}
