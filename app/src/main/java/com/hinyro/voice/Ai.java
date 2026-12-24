package com.hinyro.voice;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** Разговор с Gemini. Ключ пользователь вводит сам, он хранится только на телефоне. */
final class Ai {
    private static final String[] MODELS = {"gemini-3.5-flash-lite", "gemini-3.8-flash"};
    private static final List<String[]> history = new ArrayList<>();

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("ai", Context.MODE_PRIVATE);
    }

    /** Ответ приходит в главный поток. */
    static void ask(Context c, String question, Consumer<String> answer) {
        String key = prefs(c).getString("key", "");
        if (key.isEmpty()) {
            answer.accept("Чтобы я отвечал на вопросы, откройте приложение и добавьте ключ ИИ");
            return;
        }
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String reply = "Не получилось связаться с ИИ. Проверьте интернет";
            for (String model : MODELS) {
                try {
                    HttpURLConnection h = (HttpURLConnection) new URL(
                            "https://generativelanguage.googleapis.com/v1beta/models/" + model
                                    + ":generateContent").openConnection();
                    h.setConnectTimeout(10000);
                    h.setReadTimeout(20000);
                    h.setDoOutput(true);
                    h.setRequestProperty("Content-Type", "application/json");
                    h.setRequestProperty("x-goog-api-key", key);
                    try (OutputStream out = h.getOutputStream()) {
                        out.write(body(question).getBytes(StandardCharsets.UTF_8));
                    }
                    int code = h.getResponseCode();
                    if (code != 200) {
                        if (code == 429) reply = "Бесплатный лимит пока исчерпан, попробуйте позже";
                        else if (code == 400 || code == 403) reply = "Проверьте ключ ИИ. Ошибка " + code;
                        else reply = "ИИ не ответил. Ошибка " + code;
                        continue;
                    }
                    try (InputStream in = h.getInputStream();
                         Scanner s = new Scanner(in, "UTF-8").useDelimiter("\\A")) {
                        JSONArray parts = new JSONObject(s.next()).getJSONArray("candidates")
                                .getJSONObject(0).getJSONObject("content").getJSONArray("parts");
                        StringBuilder text = new StringBuilder();
                        for (int i = 0; i < parts.length(); i++)
                            if (!parts.getJSONObject(i).optBoolean("thought"))
                                text.append(parts.getJSONObject(i).optString("text"));
                        reply = text.toString().replaceAll("[*#`<>]", "").trim();
                    }
                    synchronized (history) {
                        history.add(new String[]{question, reply});
                        while (history.size() > 6) history.remove(0);
                    }
                    break;
                } catch (Exception ignored) {}
            }
            String result = reply;
            main.post(() -> answer.accept(result));
        }).start();
    }

    private static String body(String question) throws Exception {
        JSONArray contents = new JSONArray();
        synchronized (history) {
            for (String[] turn : history) {
                contents.put(message("user", turn[0]));
                contents.put(message("model", turn[1]));
            }
        }
        contents.put(message("user", question));
        String system = "Ты Джарвис, голосовой помощник на Android. Фраза получена распознаванием речи "
                + "и может быть с ошибками: пойми смысл сам. Есть три вида ответа. "
                + "1) Разговор или вопрос: ответь по-русски, коротко, без разметки и эмодзи. "
                + "2) Действие из списка, первая строка: КОМАНДА: и одна из форм: позвони <имя>; ответь; сбрось; "
                + "включи мой плейлист; выключи музыку; следующий трек; включи фонарик; громкость <число>; "
                + "будильник на <часы> <минуты>; таймер на <число> минут. "
                + "3) Всё, что делается внутри приложений: первая строка ШАГИ: дальше по одному шагу в строке: "
                + "ОТКРОЙ <приложение>; НАЖМИ <надпись на кнопке или имя>; ВВЕДИ <текст>; "
                + "ЛИСТАЙ вниз|вверх|влево|вправо; НАЗАД; ДОМОЙ; ЖДИ. "
                + "Экрана ты не видишь, надписи называй так, как они обычно выглядят. "
                + "Если нужное приложение уже открыто, не пиши ОТКРОЙ. Сейчас открыто: " + PlayService.currentApp() + ". "
                + "Пример, чат Кости в Телеграме: ОТКРОЙ Telegram, НАЖМИ Поиск, ВВЕДИ Костя, НАЖМИ Костя. "
                + "Нажимать Отправить можно только если пользователь прямо попросил отправить, "
                + "и тогда после открытия чата: НАЖМИ Сообщение, ВВЕДИ <текст>, НАЖМИ Отправить. "
                + "Никогда не планируй оплату, переводы, покупки и удаление.";
        return new JSONObject()
                .put("system_instruction", new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", system))))
                .put("contents", contents).toString();
    }

    private static JSONObject message(String role, String text) throws Exception {
        return new JSONObject().put("role", role)
                .put("parts", new JSONArray().put(new JSONObject().put("text", text)));
    }
}
