package com.example.dialertheme;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/**
 * پیامک ورودی وقتی برنامه پیامک پیش‌فرض است.
 * فرستنده‌ی مسدود: پیامک اصلاً ذخیره نمی‌شود (از گوشی پنهان و حذف می‌شود).
 */
public class SmsDeliverReceiver extends BroadcastReceiver {

    private static final String CHANNEL = "sms";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null || !Telephony.Sms.Intents.SMS_DELIVER_ACTION.equals(intent.getAction())) return;
        SmsMessage[] msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (msgs == null || msgs.length == 0 || msgs[0] == null) return;

        String sender = msgs[0].getDisplayOriginatingAddress();
        StringBuilder body = new StringBuilder();
        for (SmsMessage m : msgs) {
            if (m != null && m.getDisplayMessageBody() != null) body.append(m.getDisplayMessageBody());
        }
        if (SmsStore.isBlocked(ctx, sender)) return;

        long now = System.currentTimeMillis();
        SmsStore.insert(ctx, sender, body.toString(), now, false);
        notifyNew(ctx, sender, body.toString());
    }

    private void notifyNew(Context ctx, String sender, String body) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "پیامک", NotificationManager.IMPORTANCE_HIGH));
            b = new Notification.Builder(ctx, CHANNEL);
        } else {
            b = new Notification.Builder(ctx);
        }
        b.setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(sender)
                .setContentText(body)
                .setAutoCancel(true);
        nm.notify((int) (System.currentTimeMillis() % 100000), b.build());
    }
}
