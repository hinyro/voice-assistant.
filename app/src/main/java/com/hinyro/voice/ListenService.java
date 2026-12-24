package com.hinyro.voice;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;
import org.vosk.android.StorageService;

/** Слушает микрофон и ждёт слово "Джарвис". Всё распознаётся на телефоне. */
public class ListenService extends Service implements RecognitionListener {
    private static final String CHANNEL = "listen";
    private static ListenService running;
    private static final long WINDOW = 20000;
    /** Модель может услышать "Джарвис" по-разному. */
    private static final Pattern WAKE = Pattern.compile("(^| )(джарвис|джарвиз|джервис|джервиз|жарвис|чарвис|джарви|дарвис|джар вис)(?= |$)");
    private Model model;
    private SpeechService speech;
    private boolean started, destroyed;
    private long awakeUntil;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pending;
    private String heard = "";

    static void pause(boolean on) {
        if (running == null || running.speech == null) return;
        running.speech.setPause(on);
        // Пока Джарвис отвечал, время на следующую команду не тратилось.
        long now = SystemClock.elapsedRealtime();
        if (!on && running.awakeUntil > 0 && now - running.awakeUntil < 15000)
            running.awakeUntil = now + WINDOW;
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || "stop".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (started) return START_NOT_STICKY;
        started = true;
        running = this;
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Фоновый режим", NotificationManager.IMPORTANCE_LOW));
        if (Build.VERSION.SDK_INT >= 30)
            startForeground(1, note("Загружаюсь..."), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        else startForeground(1, note("Загружаюсь..."));
        StorageService.unpack(this, "model-ru", "model", m -> {
            if (destroyed) { m.close(); return; }
            model = m;
            try {
                speech = new SpeechService(new Recognizer(model, 16000f), 16000f);
                speech.startListening(this);
                show("Скажи «Джарвис» и команду");
            } catch (Exception e) {
                show("Микрофон недоступен");
            }
        }, e -> show("Не удалось загрузить распознавание"));
        return START_NOT_STICKY;
    }

    private Notification note(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, ListenService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Джарвис").setContentText(text)
                .setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Выключить", stop).build())
                .build();
    }

    private void show(String text) {
        getSystemService(NotificationManager.class).notify(1, note(text));
    }

    private static String read(String json, String field) {
        try { return Text.norm(new JSONObject(json).optString(field)); }
        catch (Exception e) { return ""; }
    }

    private void cancelPending() {
        if (pending != null) handler.removeCallbacks(pending);
        pending = null;
        heard = "";
    }

    /** Не ждём конца фразы от распознавания: если слова перестали меняться, выполняем. */
    @Override
    public void onPartialResult(String json) {
        String text = read(json, "partial");
        if (text.equals(heard)) return;
        cancelPending();
        heard = text;
        Matcher wake = WAKE.matcher(text);
        String command;
        if (wake.find()) command = text.substring(wake.end()).trim();
        else if (ringingCall(text) || SystemClock.elapsedRealtime() < awakeUntil) command = text;
        else return;
        command = Text.clean(command);
        if (command.isEmpty()) return;
        // Сообщения и вопросы диктуют с паузами, им даём больше времени.
        boolean quick = Text.isAction(command) && !command.matches("(напиши|отправь) .*")
                && !command.matches("(открой|запусти) телеграм.*");
        pending = () -> {
            cancelPending();
            if (speech != null) speech.reset();
            process(text);
        };
        handler.postDelayed(pending, quick ? 1300 : 1800);
    }

    @Override
    public void onResult(String json) {
        cancelPending();
        process(read(json, "text"));
    }

    private boolean ringingCall(String command) {
        return Text.callCommand(command) != 0 && ((AudioManager) getSystemService(AUDIO_SERVICE))
                .getMode() == AudioManager.MODE_RINGTONE;
    }

    private void process(String text) {
        if (text.isEmpty()) return;
        Matcher wake = WAKE.matcher(text);
        String command;
        boolean called = wake.find();
        if (called) command = text.substring(wake.end()).trim();
        else if (ringingCall(text) || SystemClock.elapsedRealtime() < awakeUntil) command = text;
        else return;
        command = Text.clean(command);
        if (!called && !ringingCall(command)) {
            if (command.matches("(спасибо|хватит|отбой|все)")) {
                awakeUntil = 0;
                Voice.say(this, "Хорошо");
                return;
            }
            // Без имени не реагируем на обрывки и на слова из играющей музыки.
            boolean music = ((AudioManager) getSystemService(AUDIO_SERVICE)).isMusicActive();
            boolean known = Text.isAction(command)
                    || command.matches("(.* )?(громче|тише|пауза|стоп|дальше|следующ.*|фонарик|врем.*|листай.*|пролистай.*|останови.*|нажми.*|назад)( .*)?");
            if (!known && (music || command.split(" ").length < 2)) return;
        }
        if (command.isEmpty()) {
            awakeUntil = SystemClock.elapsedRealtime() + WINDOW;
            Voice.say(this, "Слушаю");
            return;
        }
        awakeUntil = SystemClock.elapsedRealtime() + WINDOW;
        String direct = Quick.run(this, command);
        if (direct != null) { Voice.say(this, direct); return; }
        if (Agent.simple(this, command)) { execute(command); return; }
        String question = command;
        Ai.ask(this, question, reply -> {
            if (destroyed) return;
            if (Agent.isSteps(reply)) {
                if (PlayService.enabled()) {
                    Voice.say(this, "Выполняю");
                    PlayService.run(reply.substring(5).trim().split("\n"));
                } else Voice.say(this, "Включите Джарвиса в специальных возможностях");
            } else if (reply.startsWith("КОМАНДА:"))
                execute(Text.clean(Text.norm(reply.substring(8))));
            else Voice.say(this, reply);
        });
    }

    private void execute(String command) {
        String answer = Quick.run(this, command);
        if (answer != null) { Voice.say(this, answer); return; }
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("command", command));
    }

    @Override public void onFinalResult(String json) {}
    @Override public void onTimeout() {}
    @Override public void onError(Exception e) { show("Ошибка микрофона, включи режим заново"); }

    @Override
    public void onDestroy() {
        destroyed = true;
        cancelPending();
        running = null;
        if (speech != null) { speech.stop(); speech.shutdown(); }
        if (model != null) model.close();
        super.onDestroy();
    }
}
