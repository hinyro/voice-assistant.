package com.hinyro.voice;

import java.util.Locale;

/** Разбор русских слов без зависимостей от Android. */
final class Text {
    static String norm(String s) {
        return s.toLowerCase(new Locale("ru")).replace('ё', 'е')
                .replaceAll("[^a-zа-я0-9іїєґ: ]", " ").trim().replaceAll("\\s+", " ");
    }

    /** "маме" и "Мама" дают одну основу "мам". */
    static String stem(String w) {
        while (w.length() > 2 && "аеиоуыэюяйь".indexOf(w.charAt(w.length() - 1)) >= 0)
            w = w.substring(0, w.length() - 1);
        return w;
    }

    /** 2 - точное имя, 1 - все слова запроса есть в имени, 0 - не подходит. */
    static int score(String query, String name) {
        String q = norm(query), n = norm(name);
        if (q.isEmpty()) return 0;
        if (q.equals(n)) return 2;
        for (String a : q.split(" ")) {
            boolean found = false;
            for (String b : n.split(" ")) if (stem(a).equals(stem(b))) found = true;
            if (!found) return 0;
        }
        return 1;
    }

    /** Офлайн-распознавание пишет числа словами: "семь тридцать" -> "7 30". */
    static String numbers(String s) {
        String[] small = ("ноль один два три четыре пять шесть семь восемь девять десять одиннадцать "
                + "двенадцать тринадцать четырнадцать пятнадцать шестнадцать семнадцать "
                + "восемнадцать девятнадцать").split(" ");
        String[] tens = {"двадцать", "тридцать", "сорок", "пятьдесят"};
        java.util.List<String> words = java.util.Arrays.asList(small);
        String[] in = s.split(" ");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < in.length; i++) {
            String w = in[i].equals("одну") ? "один" : in[i];
            int n = words.indexOf(w);
            int t = java.util.Arrays.asList(tens).indexOf(w);
            if (t >= 0) {
                n = (t + 2) * 10;
                int u = i + 1 < in.length ? words.indexOf(in[i + 1]) : -1;
                if (u > 0 && u < 10) { n += u; i++; }
            }
            String res = n < 0 ? w : String.valueOf(n);
            if (n == 0 && i + 1 < in.length) {
                int u = words.indexOf(in[i + 1]);
                if (u >= 0 && u < 10) { res = "0" + u; i++; }
            }
            if (out.length() > 0) out.append(' ');
            out.append(res);
        }
        return out.toString();
    }

    static boolean isAction(String s) {
        return s.matches("(позвони|набери|запусти|открой|включи|напиши|отправь) .*")
                || s.contains("будильник") || s.contains("таймер")
                || s.contains("тикток") || s.contains("тик ток");
    }

    /** Слова команды для Telegram без служебных: "напиши маме в телеграм привет" -> "маме привет". */
    static String telegram(String s) {
        return s.replaceAll("(^| )(напиши|отправь|открой)(?= |$)", "")
                .replaceAll("(^| )(сообщение|чат|переписку)( с| со)?(?= |$)", "")
                .replaceAll("(^| )(в |во )?(телеграмм?[еу]?|telegram|тг)(?= |$)", "")
                .trim().replaceAll("\\s+", " ");
    }

    static String translit(String s) {
        String ru = "абвгдежзийклмнопрстуфхцчшщъыьэюя";
        String[] en = {"a","b","v","g","d","e","zh","z","i","y","k","l","m","n","o","p","r","s",
                "t","u","f","h","ts","ch","sh","sch","","y","","e","yu","ya"};
        StringBuilder out = new StringBuilder();
        for (char c : s.toCharArray()) {
            int i = ru.indexOf(c);
            out.append(i < 0 ? String.valueOf(c) : en[i]);
        }
        return out.toString();
    }

    /** Русское произношение -> название приложения на экране. */
    static String alias(String q) {
        String[][] map = {{"телеграм","telegram"},{"ютуб","youtube"},{"ватсап","whatsapp"},
                {"вацап","whatsapp"},{"вайбер","viber"},{"инстаграм","instagram"},{"тик ток","tiktok"},
                {"тикток","tiktok"},{"хром","chrome"},{"гугл","google"},{"спотифай","spotify"},
                {"вайбере","viber"},{"телеграмм","telegram"},{"дискорд","discord"}};
        for (String[] m : map) if (m[0].equals(q)) return m[1];
        return null;
    }
}
