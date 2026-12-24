package com.example.aeropopup;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

final class MusicApps {
    static final class Entry {
        final ComponentName component;
        final String label;

        Entry(ComponentName component, String label) {
            this.component = component;
            this.label = label;
        }

        Drawable icon(PackageManager manager) {
            try {
                return manager.getActivityIcon(component);
            } catch (PackageManager.NameNotFoundException ignored) {
                return manager.getDefaultActivityIcon();
            }
        }
    }

    static List<Entry> list(Context context) {
        PackageManager manager = context.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        LinkedHashMap<String, Entry> byPackage = new LinkedHashMap<>();
        for (ResolveInfo info : manager.queryIntentActivities(launcher, 0)) {
            String pkg = info.activityInfo.packageName;
            if (pkg.equals(context.getPackageName()) || !info.activityInfo.exported) continue;
            ComponentName component = new ComponentName(pkg, info.activityInfo.name);
            byPackage.putIfAbsent(pkg, new Entry(component, info.loadLabel(manager).toString()));
        }
        ArrayList<Entry> apps = new ArrayList<>(byPackage.values());
        Collator order = Collator.getInstance();
        apps.sort((left, right) -> order.compare(left.label, right.label));
        return apps;
    }

    static Intent launchIntent(String stored) {
        ComponentName component = stored == null ? null : ComponentName.unflattenFromString(stored);
        return component == null ? null : Intent.makeMainActivity(component);
    }

    static String label(Context context, String stored) {
        Intent intent = launchIntent(stored);
        if (intent == null) return "选择音乐应用";
        PackageManager manager = context.getPackageManager();
        try {
            return manager.getActivityInfo(intent.getComponent(), 0).loadLabel(manager).toString();
        } catch (PackageManager.NameNotFoundException ignored) {
            return "重新选择音乐应用";
        }
    }
}
