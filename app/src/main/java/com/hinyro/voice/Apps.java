package com.hinyro.voice;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

/** Находит установленное приложение, даже если название сказано неточно. */
final class Apps {
    static ResolveInfo find(Context c, String name) {
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager pm = c.getPackageManager();
        String wanted = Text.norm(name), alias = Text.alias(wanted);
        ResolveInfo best = null;
        double bestScore = 0.55;
        for (ResolveInfo app : pm.queryIntentActivities(main, 0)) {
            String label = Text.norm(app.loadLabel(pm).toString());
            double score = Math.max(Text.score(wanted, label), Text.score(Text.translit(wanted), label));
            if (alias != null) score = Math.max(score, Text.score(alias, label));
            score = Math.max(score, Text.similar(wanted, label));
            if (score > bestScore) { best = app; bestScore = score; }
        }
        return best;
    }

    static boolean open(Context c, String name) {
        ResolveInfo app = find(c, name);
        if (app == null) return false;
        c.startActivity(c.getPackageManager().getLaunchIntentForPackage(app.activityInfo.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }
}
