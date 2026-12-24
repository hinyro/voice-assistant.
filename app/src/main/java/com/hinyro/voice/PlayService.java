package com.hinyro.voice;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.pm.PackageManager;
import android.graphics.Path;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;

/** Нажимает, листает и вводит текст по команде. Экран читает только во время команды. */
public class PlayService extends AccessibilityService {
    private static PlayService running;
    private final Handler handler = new Handler(Looper.getMainLooper());

    static boolean enabled() { return running != null; }

    static String currentApp() {
        if (running == null) return "";
        AccessibilityNodeInfo root = running.getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return "";
        try {
            PackageManager pm = running.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(root.getPackageName().toString(), 0))
                    .toString();
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    static void pressPlay() {
        if (running == null) return;
        running.handler.removeCallbacksAndMessages(null);
        // Даём плейлисту загрузиться, чтобы не нажать кнопку на прошлом экране.
        running.handler.postDelayed(() -> running.play(0), 3000);
    }

    private void play(int attempt) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && "com.soundcloud.android".contentEquals(String.valueOf(root.getPackageName()))
                && clickPlay(root)) return;
        if (attempt < 8) handler.postDelayed(() -> play(attempt + 1), 1000);
    }

    private boolean clickPlay(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if ((isPlay(node.getContentDescription()) || isPlay(node.getText())) && press(node)) return true;
        for (int i = 0; i < node.getChildCount(); i++)
            if (clickPlay(node.getChild(i))) return true;
        return false;
    }

    private static boolean isPlay(CharSequence label) {
        return label != null && label.toString().toLowerCase(Locale.ROOT).trim()
                .matches("(shuffle )?play( button| playlist| all)?|воспроизвести( все)?|слушать|играть");
    }

    private static boolean press(AccessibilityNodeInfo node) {
        for (AccessibilityNodeInfo n = node; n != null; n = n.getParent())
            if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }

    /** Выполняет строки вида "НАЖМИ Поиск" по очереди. */
    static void run(String[] steps) {
        if (running == null) return;
        running.handler.removeCallbacksAndMessages(null);
        running.step(steps, 0, 0);
    }

    private void step(String[] steps, int i, int attempt) {
        if (i >= steps.length) return;
        String line = steps[i].trim();
        int space = line.indexOf(' ');
        String verb = (space < 0 ? line : line.substring(0, space)).toUpperCase(Locale.ROOT);
        String arg = space < 0 ? "" : line.substring(space + 1).trim();
        boolean done = true;
        int pause = 1200;
        switch (verb) {
            case "ОТКРОЙ":
                if (!Apps.open(this, arg)) { Voice.say(this, "Не нашёл приложение " + arg); return; }
                pause = 2500;
                break;
            case "НАЖМИ":
                if (Text.norm(arg).matches("(.* )?(оплат|куп|перевес|перевод|удал|pay|buy|delete|send money).*")) {
                    Voice.say(this, "Это нажмите сами");
                    return;
                }
                done = tap(getRootInActiveWindow(), Text.norm(arg), true)
                        || tap(getRootInActiveWindow(), Text.norm(arg), false);
                break;
            case "ВВЕДИ": done = type(arg); break;
            case "ЛИСТАЙ": swipe(Text.norm(arg)); break;
            case "НАЗАД": performGlobalAction(GLOBAL_ACTION_BACK); break;
            case "ДОМОЙ": performGlobalAction(GLOBAL_ACTION_HOME); break;
            default: pause = 1500;
        }
        if (done) handler.postDelayed(() -> step(steps, i + 1, 0), pause);
        else if (attempt < 5) handler.postDelayed(() -> step(steps, i, attempt + 1), 800);
        else Voice.say(this, "Не нашёл на экране: " + arg);
    }

    private boolean tap(AccessibilityNodeInfo node, String wanted, boolean exact) {
        if (node == null || wanted.isEmpty()) return false;
        // Поле ввода с таким же текстом нажимать не нужно: это то, что мы сами напечатали.
        if (!node.isEditable() && node.isVisibleToUser()
                && (matches(node.getText(), wanted, exact)
                || matches(node.getContentDescription(), wanted, exact)) && press(node)) return true;
        for (int i = 0; i < node.getChildCount(); i++)
            if (tap(node.getChild(i), wanted, exact)) return true;
        return false;
    }

    private static boolean matches(CharSequence label, String wanted, boolean exact) {
        if (label == null) return false;
        String have = Text.norm(label.toString());
        if (have.isEmpty()) return false;
        String[][] same = {{"поиск", "search"}, {"отправить", "send"}, {"назад", "back"}};
        for (String[] pair : same)
            if (wanted.equals(pair[0]) && have.equals(pair[1])) return true;
        if (exact) return have.equals(wanted) || Text.translit(have).equals(Text.translit(wanted));
        return Text.score(wanted, have) > 0 || Text.similar(wanted, have) > 0.7;
    }

    private boolean type(String text) {
        AccessibilityNodeInfo field = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null) field = editable(getRootInActiveWindow());
        if (field == null) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    private AccessibilityNodeInfo editable(AccessibilityNodeInfo node) {
        if (node == null || node.isEditable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = editable(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    static boolean scroll(String direction) {
        if (running == null) return false;
        running.swipe(direction);
        return true;
    }

    /** "вниз" показывает то, что ниже: палец идёт вверх. */
    private void swipe(String direction) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        float x = m.widthPixels / 2f, y = m.heightPixels / 2f, dx = 0, dy = m.heightPixels * 0.3f;
        if (direction.contains("вверх") || direction.contains("назад")) dy = -dy;
        if (direction.contains("влево")) { dx = -m.widthPixels * 0.4f; dy = 0; }
        if (direction.contains("вправо")) { dx = m.widthPixels * 0.4f; dy = 0; }
        Path path = new Path();
        path.moveTo(x - dx, y + dy);
        path.lineTo(x + dx, y - dy);
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 250)).build(), null, null);
    }

    @Override protected void onServiceConnected() { running = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    @Override
    public void onDestroy() {
        running = null;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
