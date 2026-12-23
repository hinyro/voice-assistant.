package com.hinyro.voice;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;

/** Нажимает "играть" в SoundCloud. Другие приложения этой службе не видны. */
public class PlayService extends AccessibilityService {
    private static PlayService running;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int attempts;

    static boolean enabled() { return running != null; }

    static void pressPlay() {
        if (running == null) return;
        running.handler.removeCallbacksAndMessages(null);
        running.attempts = 0;
        // Даём плейлисту загрузиться, чтобы не нажать кнопку на прошлом экране.
        running.handler.postDelayed(running::attempt, 3000);
    }

    private void attempt() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && "com.soundcloud.android".contentEquals(String.valueOf(root.getPackageName()))
                && click(root)) return;
        if (++attempts < 8) handler.postDelayed(this::attempt, 1000);
    }

    private boolean click(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (isPlay(node.getContentDescription()) || isPlay(node.getText())) {
            for (AccessibilityNodeInfo n = node; n != null; n = n.getParent())
                if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        for (int i = 0; i < node.getChildCount(); i++)
            if (click(node.getChild(i))) return true;
        return false;
    }

    private static boolean isPlay(CharSequence label) {
        if (label == null) return false;
        return label.toString().toLowerCase(Locale.ROOT).trim()
                .matches("(shuffle )?play( button| playlist| all)?|воспроизвести( все)?|слушать|играть");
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
