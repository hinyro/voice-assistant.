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
