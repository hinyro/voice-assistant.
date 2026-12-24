package com.hinyro.voice;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.telecom.TelecomManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.view.KeyEvent;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Команды, для которых не нужно открывать приложение. */
final class Quick {
    /** Возвращает ответ или null, если команда не из этого списка. */
    static String run(Context c, String s) {
        if (Text.isMessage(s)) return null;
        try {
            if (s.matches("(стоп|пауза|останови|остановить|выключи)( (музыку|трек|песню|видео))?")
                    && !s.equals("выключи"))
                return media(c, KeyEvent.KEYCODE_MEDIA_PAUSE, "Пауза");
            if (s.matches("(дальше|переключи|пропусти)( (трек|песню))?"))
                return media(c, KeyEvent.KEYCODE_MEDIA_NEXT, "Следующий трек");
            if (s.matches("(листай|пролистай|промотай|прокрути|крути|мотай|свайпни)( (вниз|вверх|влево|вправо|дальше|назад|еще|видео|ленту|страницу))*")
                    || s.matches("(следующее|следующий)( видео| ролик)"))
                return PlayService.scroll(s) ? "Листаю"
                        : "Включите Джарвиса в специальных возможностях";
            int call = Text.callCommand(s);
            if (call != 0) return phone(c, call > 0);
            if (s.matches("(выключи|останови|убери|поставь на паузу) (музыку|песню|трек)"))
                return media(c, KeyEvent.KEYCODE_MEDIA_PAUSE, "Музыка на паузе");
            if (s.matches("((включи|выключи|отключи|зажги|потуши) )?фонар[а-я]*")) return torch(c, !(s.contains("выключ") || s.contains("отключ")));
            if (s.split(" ").length <= 5 && s.matches("(.* )?(громче|потише|тише|громкость|громкости|звук)( .*)?"))
                return volume(c, s);
            Locale ru = new Locale("ru");
            if (s.contains("сколько врем") || s.contains("который час"))
                return "Сейчас " + new SimpleDateFormat("H:mm", ru).format(new Date());
            if (s.contains("какое число") || s.contains("какой день") || s.contains("какая дата"))
                return "Сегодня " + new SimpleDateFormat("EEEE, d MMMM", ru).format(new Date());
            if (s.matches("((сколько|какой) )?(сейчас )?(у меня )?(заряд|заряда|батарея|батареи|зарядки)( батареи| телефона| на телефоне)?"))
                return "Заряд " + ((BatteryManager) c.getSystemService(Context.BATTERY_SERVICE))
                        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + " процентов";
            if (s.startsWith("следующ")) return media(c, KeyEvent.KEYCODE_MEDIA_NEXT, "Следующий трек");
            if (s.startsWith("предыдущ")) return media(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Предыдущий трек");
            if (s.equals("пауза") || s.equals("стоп")) return media(c, KeyEvent.KEYCODE_MEDIA_PAUSE, "Пауза");
            if (s.startsWith("продолж")) return media(c, KeyEvent.KEYCODE_MEDIA_PLAY, "Продолжаю");
            if (s.matches("(подбрось|брось|кинь) монет[а-я]*|орел или решка")) return Math.random() < 0.5 ? "Орёл" : "Решка";
            return null;
        } catch (Exception e) {
            return "Не получилось";
        }
    }

    private static String phone(Context c, boolean accept) {
        if (c.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED)
            return "Дайте разрешение на звонки: включите фоновый режим заново";
        TelecomManager phone = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
        if (accept) {
            phone.acceptRingingCall();
            return "Принимаю";
        }
        if (Build.VERSION.SDK_INT < 28) return "На этой версии Андроид сбросить не могу";
        return phone.endCall() ? "Сбрасываю" : "Сейчас нет звонка";
    }

    static void play(Context c) {
        media(c, KeyEvent.KEYCODE_MEDIA_PLAY, "");
    }

    private static String media(Context c, int key, String answer) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        return answer;
    }

    private static String volume(Context c, String s) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int stream = AudioManager.STREAM_MUSIC;
        int max = am.getStreamMaxVolume(stream), now = am.getStreamVolume(stream);
        int step = Math.max(1, max / 5);
        Matcher m = Pattern.compile("\\d+").matcher(Text.numbers(s).replace("сто", "100"));
        int value;
        if (m.find()) value = Math.round(max * Math.min(100, Integer.parseInt(m.group())) / 100f);
        else if (s.contains("максим") || s.contains("полную")) value = max;
        else if (s.contains("громч") || s.contains("прибав") || s.contains("увелич")) value = now + step;
        else if (s.contains("тише") || s.contains("убав") || s.contains("уменьш")) value = now - step;
        else if (s.contains("выключ") || s.contains("убери")) value = 0;
        else if (s.contains("включи")) value = max / 2;
        else return "Громкость " + Math.round(100f * now / max) + " процентов";
        value = Math.max(0, Math.min(max, value));
        am.setStreamVolume(stream, value, AudioManager.FLAG_SHOW_UI);
        return "Громкость " + Math.round(100f * value / max) + " процентов";
    }

    private static String torch(Context c, boolean on) throws Exception {
        CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
        for (String id : cm.getCameraIdList()) {
            Boolean flash = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (flash != null && flash) {
                cm.setTorchMode(id, on);
                return on ? "Фонарик включён" : "Фонарик выключен";
            }
        }
        return "Фонарика нет";
    }
}
