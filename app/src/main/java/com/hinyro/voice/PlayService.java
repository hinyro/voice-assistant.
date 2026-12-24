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

/** Глаза и пальцы Джарвиса. Экран читает только во время команды. */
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

    private final java.util.List<AccessibilityNodeInfo> nodes = new java.util.ArrayList<>();
    private final java.util.List<String> labels = new java.util.ArrayList<>();

    /** Банки, кошельки и хранилища паролей не читаем. */
    private static final String PRIVATE = ".*(bank|банк|privat|приват|ftband|mono|моно|sber|сбер|tinkoff|tbank|oschad|ощад"
            + "|raiff|райф|alfa|альфа|pumb|abank|wallet|кошел|paypal|revolut|authenticator|password|парол|bitwarden|keepass).*";

    /** Пронумерованный список того, что видно на экране. */
    static String screen() {
        if (running == null) return "недоступен";
        running.nodes.clear();
        running.labels.clear();
        AccessibilityNodeInfo root = running.getRootInActiveWindow();
        if (root == null) return "пусто";
        String app = currentApp();
        if ((root.getPackageName() + " " + app).toLowerCase(Locale.ROOT).matches(PRIVATE))
            return "Приложение " + app + " закрыто для чтения ради безопасности";
        StringBuilder out = new StringBuilder("Приложение: " + app + "\n");
        running.collect(root, out);
        return out.toString();
    }

    private void collect(AccessibilityNodeInfo node, StringBuilder out) {
        if (node == null || nodes.size() >= 150 || node.isPassword()) return;
        if (node.isVisibleToUser()) {
            String own = own(node);
            boolean clickable = node.isClickable() || node.isEditable();
            if (clickable || !own.isEmpty()) {
                String label = own.isEmpty() ? inside(node, 0) : own;
                if (label.length() > 80) label = label.substring(0, 80);
                android.graphics.Rect r = new android.graphics.Rect();
                node.getBoundsInScreen(r);
                DisplayMetrics m = getResources().getDisplayMetrics();
                String type = node.isEditable() ? "поле" : clickable ? "кнопка" : "текст";
                out.append(nodes.size()).append(' ').append(type).append(" \"").append(label).append("\" ")
                        .append(100 * r.centerX() / m.widthPixels).append("%,")
                        .append(100 * r.centerY() / m.heightPixels).append("%\n");
                nodes.add(node);
                labels.add(label);
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChild(i), out);
    }

    private static String own(AccessibilityNodeInfo node) {
        CharSequence t = node.getText() != null ? node.getText() : node.getContentDescription();
        if (t == null && node.isEditable()) t = node.getHintText();
        return t == null ? "" : t.toString().replace('\n', ' ').trim();
    }

    private static String inside(AccessibilityNodeInfo node, int depth) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < node.getChildCount() && depth < 3 && s.length() < 80; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null || child.isPassword()) continue;
            String t = own(child);
            if (t.isEmpty()) t = inside(child, depth + 1);
            if (!t.isEmpty()) s.append(t).append(' ');
        }
        return s.toString().trim();
    }

    static String label(int i) {
        return running == null || i < 0 || i >= running.labels.size() ? "" : running.labels.get(i);
    }

    static boolean tap(int i) {
        if (running == null || i < 0 || i >= running.nodes.size()) return false;
        AccessibilityNodeInfo node = running.nodes.get(i);
        if (node.isClickable() && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        // Не все кнопки отвечают на программное нажатие, тогда касаемся экрана.
        android.graphics.Rect r = new android.graphics.Rect();
        node.getBoundsInScreen(r);
        if (r.isEmpty()) return press(node);
        Path path = new Path();
        path.moveTo(Math.max(0, r.centerX()), Math.max(0, r.centerY()));
        return running.dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 60)).build(), null, null);
    }

    static boolean type(int i, String text) {
        if (running == null || i < 0 || i >= running.nodes.size() || text.isEmpty()) return false;
        AccessibilityNodeInfo node = running.nodes.get(i);
        if (!node.isEditable() || node.isPassword()) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    static void back() { if (running != null) running.performGlobalAction(GLOBAL_ACTION_BACK); }

    static void home() { if (running != null) running.performGlobalAction(GLOBAL_ACTION_HOME); }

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
