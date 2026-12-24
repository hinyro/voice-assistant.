package com.hinyro.voice;

import android.content.Context;

/** Решает, что выполнить сразу, а что отдать ИИ, и выполняет его ответ. */
final class Agent {
    static boolean hasKey(Context c) {
        return !Ai.prefs(c).getString("key", "").isEmpty();
    }

    /** Простые команды выполняются без ИИ, так быстрее. */
    static boolean simple(Context c, String s) {
        if (!hasKey(c)) return Text.isAction(s);
        if (Text.isPlaylist(s) || s.contains("будильник") || s.contains("таймер")) return true;
        if (s.matches("(позвони|набери) .*") || s.matches("(закрой|сверни)( приложение)?")) return true;
        return s.matches("(открой|запусти|включи) [^ ]+( [^ ]+)?") && !s.contains("чат")
                && Apps.find(c, s.substring(s.indexOf(' ') + 1)) != null;
    }

    static boolean isScreen(String reply) {
        return reply.startsWith("ЭКРАН:");
    }
}
