package com.hinyro.voice;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;
import org.vosk.android.StorageService;

/** Слушает микрофон и ждёт слово "ассистент". Всё распознаётся на телефоне. */
public class ListenService extends Service implements RecognitionListener {
    private static final String CHANNEL = "listen";
    private static ListenService running;
    private Model model;
    private SpeechService speech;
    private boolean started, destroyed;
    private long awakeUntil;

    static void pause(boolean on) {
        if (running != null && running.speech != null) running.speech.setPause(on);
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
                show("Скажи «ассистент» и команду");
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
                .setContentTitle("Голос").setContentText(text)
                .setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Выключить", stop).build())
                .build();
    }

    private void show(String text) {
        getSystemService(NotificationManager.class).notify(1, note(text));
    }

    @Override
    public void onResult(String json) {
        String text;
        try { text = Text.norm(new JSONObject(json).optString("text")); }
        catch (Exception e) { return; }
        if (text.isEmpty()) return;
        int at = text.indexOf("ассистент");
        String command;
        if (at >= 0) {
            int space = text.indexOf(' ', at);
            command = space < 0 ? "" : text.substring(space + 1);
        } else if (SystemClock.elapsedRealtime() < awakeUntil) command = text;
        else return;
        if (command.isEmpty()) {
            awakeUntil = SystemClock.elapsedRealtime() + 8000;
            beep();
            return;
        }
        awakeUntil = 0;
        beep();
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("command", command));
    }

    private void beep() {
        ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 70);
        tone.startTone(ToneGenerator.TONE_PROP_BEEP, 150);
        new android.os.Handler(getMainLooper()).postDelayed(tone::release, 400);
    }

    @Override public void onPartialResult(String json) {}
    @Override public void onFinalResult(String json) {}
    @Override public void onTimeout() {}
    @Override public void onError(Exception e) { show("Ошибка микрофона, включи режим заново"); }

    @Override
    public void onDestroy() {
        destroyed = true;
        running = null;
        if (speech != null) { speech.stop(); speech.shutdown(); }
        if (model != null) model.close();
        super.onDestroy();
    }
}
