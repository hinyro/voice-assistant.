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
        if (w.equals("павел")) return "павл";
        if (w.equals("лев")) return "льв";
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
            for (String b : n.split(" ")) {
                if (stem(a).equals(stem(b))) found = true;
                // "Иваном", "Артемом"
                if (a.length() > 4 && (a.endsWith("ом") || a.endsWith("ем"))
                        && stem(a.substring(0, a.length() - 2)).equals(stem(b))) found = true;
            }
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
        return isPlaylist(s) || s.matches("(закрой|сверни|выйди)( .*)?") || s.matches("(позвони|набери|запусти|открой|включи|напиши|отправь) .*")
                || s.contains("будильник") || s.contains("таймер")
                || s.contains("тикток") || s.contains("тик ток");
    }

    /** "открой телеграм и напиши маме" -> "напиши в телеграм маме". */
    static String clean(String s) {
        // Вежливые слова в начале и другие формы глаголов.
        s = s.replaceFirst("^((а|ну|и|так|теперь|давай|слушай|пожалуйста|можешь|можно|сможешь|ты|мне|надо|нужно|хочу|быстро|еще) )+", "");
        String[][] verbs = {{"открыть|откройте|открывай","открой"},{"закрыть|закройте|закрывай","закрой"},
                {"запустить|запустите|запускай","запусти"},{"включить|включите|включай","включи"},
                {"выключить|выключите|выключай","выключи"},{"позвонить|позвоните|звони|позвони ка","позвони"},
                {"набрать|наберите","набери"},{"написать|напишите","напиши"},{"отправить|отправьте","отправь"}};
        for (String[] v : verbs) s = s.replaceFirst("^(" + v[0] + ")(?= |$)", v[1]);
        s = s.replaceFirst("^(открой|закрой|запусти|включи|позвони|набери) (пожалуйста |мне )+", "$1 ")
                .replaceFirst("^(открой|закрой|запусти|включи) приложение ", "$1 ");
        if (!s.startsWith("напиши") && !s.startsWith("отправь")) s = s.replaceFirst(" пожалуйста$", "");
        String tg = "(телеграмм?[еу]?|telegram|тг)";
        s = s.replaceFirst("^(открой|запусти|включи|зайди в) " + tg + "( и)? (?=напиши|отправь)(напиши|отправь)",
                "напиши в телеграм");
        s = s.replaceFirst("^(открой|запусти|зайди в) " + tg + "( и)? (?=(открой )?(чат|переписку) )(открой )?",
                "открой ");
        s = s.replaceFirst("^(открой|запусти|включи) (?=(напиши|отправь) )", "");
        return s.replaceFirst("^(в |во )" + tg + " (напиши|отправь)", "напиши в телеграм");
    }

    /** 1 - принять звонок, -1 - сбросить, 0 - это не про звонок. */
    static int callCommand(String s) {
        if (s.matches("(ответь|ответить|прими|принять|возьми|подними)( на)?( (трубку|звонок|вызов))?")) return 1;
        if (s.matches("(сбрось|сбросить|сбрасывай|отклони|отклонить|положи|заверши|отбей|скинь)( (трубку|звонок|вызов))?")) return -1;
        return 0;
    }

    static boolean isMessage(String s) {
        return !isTikTok(s) && (s.matches("(напиши|отправь) .*")
                || s.matches("открой (чат|переписку) .*"));
    }

    private static final String TIKTOK = "(тикток[еу]?|тик ток[еу]?)";
    private static final String TG = "(в |во )?(телеграмм?[еу]?|telegram|тг)";

    static boolean isTikTok(String s) {
        return s.matches("((открой|запусти|включи|найди) (.* )?|(напиши|отправь) (в )?|(в )?)"
                + TIKTOK + "( .*)?");
    }

    /** Убирает служебные слова только в начале и в конце, середину сообщения не трогает. */
    static String telegram(String s) {
        return s.replaceFirst("^(напиши|отправь|открой)( |$)", "")
                .replaceFirst("^" + TG + "( |$)", "")
                .replaceFirst("^(сообщение|чат|переписку)( |$)", "")
                .replaceFirst("^(с|со) ", "")
                .replaceFirst("^" + TG + "( |$)", "")
                .replaceFirst("(^| )" + TG + "$", "")
                .trim();
    }

    static String message(String rest) {
        return rest.replaceFirst("^" + TG + "( |$)", "").replaceFirst("^что ", "").trim();
    }

    /** "полчаса", "час тридцать", "две минуты" -> секунды. */
    static int seconds(String spoken) {
        String s = numbers(spoken.replaceAll("пол ?часа", "1800 секунд")
                .replaceAll("полтора часа", "5400 секунд")
                .replaceAll("полторы минуты", "90 секунд")
                .replaceAll("пол ?минуты", "30 секунд"));
        int total = 0, number = -1, unit = 0;
        for (String w : s.split(" ")) {
            if (w.matches("\\d{1,5}")) number = Integer.parseInt(w);
            else if (w.matches("час|часа|часов")) unit = 3600;
            else if (w.matches("минут|минуты|минуту|минута")) unit = 60;
            else if (w.matches("секунд|секунды|секунду|секунда")) unit = 1;
            else continue;
            if (!w.matches("\\d+")) {
                total += (number < 0 ? 1 : number) * unit;
                number = -1;
            }
        }
        // Число без единицы: после часов это минуты, после минут секунды, само по себе минуты.
        if (number >= 0) total += number * (unit == 60 ? 1 : 60);
        return total == 0 ? 60 : total;
    }

    /** {часы, минуты} или null. Понимает "полвосьмого" и "семь тридцать вечера". */
    static int[] time(String spoken) {
        String[] ordinal = {"первого","второго","третьего","четвертого","пятого","шестого",
                "седьмого","восьмого","девятого","десятого","одиннадцатого","двенадцатого"};
        String s = numbers(spoken).replaceAll(" (часов|часа|час)(?= |$)", "");
        int h = -1, min = 0;
        for (int i = 0; i < ordinal.length; i++)
            if (s.matches("(.* )?(пол ?|половину |половина )" + ordinal[i] + "( .*)?")) {
                h = i == 0 ? 12 : i;
                min = 30;
            }
        if (h < 0) {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(\\d{1,2})(?:[: ](\\d{2}))?").matcher(s);
            if (m.find()) {
                h = Integer.parseInt(m.group(1));
                if (m.group(2) != null) min = Integer.parseInt(m.group(2));
            } else if (s.matches("(.* )?на час( .*)?")) h = 1;
            else return null;
        }
        if ((s.contains("вечера") || s.contains(" дня")) && h < 12) h += 12;
        return h > 23 || min > 59 ? null : new int[]{h, min};
    }

    /** Сравнивает по звучанию: "саундклауд" и "SoundCloud", "спотифай" и "Spotify". */
    static double similar(String russian, String label) {
        String a = sound(translit(norm(russian)));
        double best = 0;
        StringBuilder start = new StringBuilder();
        for (String word : norm(label).split(" ")) {
            start.append(word);
            String b = sound(start.toString());
            if (a.length() < 4 || b.length() < 3) continue;
            best = Math.max(best, 1.0 - (double) distance(a, b) / Math.max(a.length(), b.length()));
        }
        return best;
    }

    private static String sound(String s) {
        return s.replace(" ", "").replace("ou", "au").replace("ow", "au").replace("ph", "f")
                .replace("ck", "k").replace("c", "k").replace("q", "k").replace("x", "ks")
                .replace("ee", "i").replace("oo", "u").replace("y", "i").replace("w", "v")
                .replaceAll("(.)\\1", "$1");
    }

    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int up = row[j];
                row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1),
                        diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                diagonal = up;
            }
        }
        return row[b.length()];
    }

    static boolean isPlaylist(String s) {
        return s.matches("(включи|запусти|открой|поставь) (мой |мою )?(плейлист|музыку)( .*)?");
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
                {"вайбере","viber"},{"телеграмм","telegram"},{"дискорд","discord"},{"саундклауд","soundcloud"},{"саунд клауд","soundcloud"}};
        for (String[] m : map) if (m[0].equals(q)) return m[1];
        return null;
    }
}
