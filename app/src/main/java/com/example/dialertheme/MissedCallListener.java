package com.example.dialertheme;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * فقط اعلان‌های «تماس از دست رفته» را پاک می‌کند تا علامت بالای صفحه از بین برود.
 * هیچ اعلان دیگری خوانده یا ذخیره نمی‌شود.
 */
public class MissedCallListener extends NotificationListenerService {

    /** نمونه‌ی فعال سرویس (وقتی دسترسی به اعلان‌ها روشن باشد) */
    static MissedCallListener instance;

    private static final String[] DIALER_PACKAGES = {
            "com.samsung.android.incallui", "com.samsung.android.dialer", "com.android.dialer",
            "com.google.android.dialer", "com.android.server.telecom", "com.android.phone"
    };

    @Override
    public void onListenerConnected() {
        instance = this;
    }

    @Override
    public void onListenerDisconnected() {
        instance = null;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (isMissed(sbn)) cancelNotification(sbn.getKey());
    }

    /** پاک کردن همه‌ی اعلان‌های تماس از دست رفته‌ی موجود (مثلاً وقتی تب تماس‌ها باز می‌شود) */
    static void clearNow() {
        MissedCallListener l = instance;
        if (l == null) return;
        try {
            for (StatusBarNotification sbn : l.getActiveNotifications()) {
                if (isMissed(sbn)) l.cancelNotification(sbn.getKey());
            }
        } catch (Exception ignored) {
        }
    }

    static boolean isMissed(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) return false;
        Notification n = sbn.getNotification();
        if (Notification.CATEGORY_MISSED_CALL.equals(n.category)) return true;
        String pkg = sbn.getPackageName();
        boolean dialer = false;
        for (String d : DIALER_PACKAGES) {
            if (d.equals(pkg)) {
                dialer = true;
                break;
            }
        }
        if (!dialer) return false;
        Bundle extras = n.extras;
        CharSequence text = extras == null ? null : extras.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence title = extras == null ? null : extras.getCharSequence(Notification.EXTRA_TITLE);
        String all = ((title == null ? "" : title.toString()) + " " + (text == null ? "" : text.toString()))
                .toLowerCase();
        return all.contains("missed") || all.contains("از دست رفته") || all.contains("بی‌پاسخ");
    }
}
