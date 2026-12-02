package com.example.dialertheme;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * دریافت پیامک‌های ورودی: هر پیامک در فهرست داخلی برنامه ذخیره می‌شود.
 * فرستنده‌های مسدود، پیامک‌هایشان در فهرست با برچسب مسدود می‌آید و اگر ممکن باشد
 * به برنامه‌های دیگر نمی‌رسد.
 */
public class SmsReceiver extends BroadcastReceiver {

    private static final String PREFS = "sms_store";
    private static final int MAX_MESSAGES = 300;

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null || !Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
        SmsMessage[] msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (msgs == null) return;
        for (SmsMessage m : msgs) {
            if (m == null) continue;
            String sender = m.getDisplayOriginatingAddress();
            String body = m.getDisplayMessageBody();
            boolean blocked = isBlocked(ctx, sender);
            addMessage(ctx, sender, body, System.currentTimeMillis());
            if (blocked && isOrderedBroadcast()) abortBroadcast();
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static synchronized void addMessage(Context c, String sender, String body, long time) {
        JSONArray old = inbox(c);
        JSONArray out = new JSONArray();
        JSONObject o = new JSONObject();
        try {
            o.put("s", sender == null ? "" : sender);
            o.put("b", body == null ? "" : body);
            o.put("t", time);
        } catch (JSONException ignored) {
        }
        out.put(o);
        for (int i = 0; i < old.length() && out.length() < MAX_MESSAGES; i++) {
            out.put(old.opt(i));
        }
        prefs(c).edit().putString("inbox", out.toString()).apply();
    }

    /** همه‌ی پیامک‌های ذخیره‌شده، جدیدترین اول */
    static JSONArray inbox(Context c) {
        try {
            return new JSONArray(prefs(c).getString("inbox", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private static JSONArray blockedArray(Context c) {
        try {
            return new JSONArray(prefs(c).getString("blocked", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    /** آخرین ۹ رقم شماره، برای مقایسه‌ی شماره‌های با قالب‌های مختلف */
    private static String tail(String n) {
        if (n == null) return null;
        String d = n.replaceAll("[^0-9]", "");
        if (d.isEmpty()) return null;
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    static boolean isBlocked(Context c, String sender) {
        String want = tail(sender);
        if (want == null) return false;
        JSONArray arr = blockedArray(c);
        for (int i = 0; i < arr.length(); i++) {
            if (want.equals(tail(arr.optString(i)))) return true;
        }
        return false;
    }

    /** حذف یک پیامک مشخص (با فرستنده و زمان) */
    static synchronized void deleteOne(Context c, String sender, long time) {
        String key = tail(sender);
        JSONArray arr = inbox(c);
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optLong("t") == time && key != null && key.equals(tail(o.optString("s")))) continue;
            out.put(arr.opt(i));
        }
        prefs(c).edit().putString("inbox", out.toString()).apply();
    }

    /** حذف همه‌ی پیامک‌های یک فرستنده از فهرست برنامه */
    static synchronized void deleteFrom(Context c, String sender) {
        String key = tail(sender);
        if (key == null) return;
        JSONArray arr = inbox(c);
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && key.equals(tail(o.optString("s")))) continue;
            out.put(arr.opt(i));
        }
        prefs(c).edit().putString("inbox", out.toString()).apply();
    }

    static synchronized void setBlocked(Context c, String sender, boolean on) {
        String want = tail(sender);
        if (want == null) return;
        JSONArray arr = blockedArray(c);
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i);
            if (!want.equals(tail(v))) out.put(v);
        }
        if (on) out.put(sender);
        prefs(c).edit().putString("blocked", out.toString()).apply();
    }
}
