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
        if (prefs(c).getString("key", "").isEmpty()) {
            answer.accept("Чтобы я отвечал на вопросы, откройте приложение и добавьте ключ ИИ");
            return;
        }
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String result;
            try {
                result = send(c, body(question), MODELS).replaceAll("[*#`<>]", "");
                if (result.startsWith("ЭКРАН")) result = "ЭКРАН:" + question;
                else synchronized (history) {
                    history.add(new String[]{question, result});
                    while (history.size() > 6) history.remove(0);
                }
            } catch (Exception e) {
                result = e.getMessage();
            }
            String reply = result;
            main.post(() -> answer.accept(reply));
        }).start();
    }

    /** Один шаг управления: сначала более умная модель. Вызывать не из главного потока. */
    static String request(Context c, String rules, String question) throws Exception {
        String body = new JSONObject()
                .put("system_instruction", new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", rules))))
                .put("contents", new JSONArray().put(message("user", question))).toString();
        return send(c, body, new String[]{"gemini-3.8-flash", "gemini-3.5-flash-lite"});
    }

    private static String send(Context c, String body, String[] models) throws Exception {
        String key = prefs(c).getString("key", "");
        String problem = "Не получилось связаться с ИИ. Проверьте интернет";
        for (String model : models) {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(
                        "https://generativelanguage.googleapis.com/v1beta/models/" + model
                                + ":generateContent").openConnection();
                h.setConnectTimeout(10000);
                h.setReadTimeout(30000);
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json");
                h.setRequestProperty("x-goog-api-key", key);
                try (OutputStream out = h.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
                int code = h.getResponseCode();
                if (code != 200) {
                    if (code == 429) problem = "Бесплатный лимит пока исчерпан, попробуйте позже";
                    else if (code == 400 || code == 403) problem = "Проверьте ключ ИИ. Ошибка " + code;
                    else problem = "ИИ не ответил. Ошибка " + code;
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
                    return text.toString().trim();
                }
            } catch (Exception ignored) {}
        }
        throw new Exception(problem);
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
                + "3) Всё, что нужно делать внутри приложений или на экране (открыть чат или сообщения, нажать, "
                + "найти, написать, листать): ответь одним словом ЭКРАН.";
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
