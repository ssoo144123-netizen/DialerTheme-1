package com.example.dialertheme;

import android.Manifest;
import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.CallLog;
import android.app.AlertDialog;
import java.util.Calendar;
import java.util.Collections;
import java.util.TreeMap;
import android.telecom.TelecomManager;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.provider.ContactsContract;
import android.media.AudioManager;
import java.io.PrintWriter;
import java.io.StringWriter;
import org.json.JSONArray;
import org.json.JSONObject;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final String[] PERMS = {
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CALL_LOG};

    private AppTheme t;
    private FrameLayout content;
    private final IconView[] tabIcons = new IconView[5];
    private final TextView[] tabLabels = new TextView[5];
    private int tab = 0;
    private String dialNumber = "";
    private String pendingCall;
    private TextView dialDisplay;
    private TextView unblockBtn;   // «رفع مسدودی» داخل شماره‌گیر
    private TextView speedHint;    // نمایش خانه‌ی شماره‌گیر سریع (مثلاً *10)
    private TextView speedDelBtn;  // حذف خانه‌ی انتخاب‌شده از خود شماره‌گیر
    private TextView smsPickBtn, waPickBtn; // پیامک و واتساپ از خود شماره‌گیر
    private LinearLayout suggestBox;        // پیشنهاد شماره‌های ذخیره‌شده/تماس‌گرفته‌شده هنگام تایپ
    private TextView redialBtn;    // تکرار تماس بعد از اشغالی یا عدم پاسخ
    private TextView addSpeedBtn;  // افزودن شماره‌ی وارد‌شده به یک خانه‌ی سریع

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private boolean has(String p) {
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        installCrashRecorder();
        t = AppTheme.current(this);
        Ui.styleWindow(this, t);
        if (b != null) {
            tab = b.getInt("tab", 0);
            dialNumber = b.getString("dial", "");
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView title = Ui.text(this, "مخاطبین و تماس", 22, t.primary);
        title.setTypeface(null, Typeface.BOLD);
        Ui.glowText(title, t.primary, t);
        title.setPadding(dp(18), dp(16), dp(18), dp(8));
        root.addView(title);

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // top glow line + tab bar
        View line = new View(this);
        line.setBackgroundColor(Ui.alpha(t.primary, t.neon ? 150 : 50));
        root.addView(line, new LinearLayout.LayoutParams(MATCH, Math.max(1, dp(1))));

        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(Ui.alpha(t.surface, 0xE6));
        String[] names = {"مخاطبین", "شماره‌گیر", "تماس‌ها", "پیامک", "تنظیمات"};
        int[] icons = {IconView.CONTACTS, IconView.KEYPAD, IconView.RECENTS, IconView.CHAT, IconView.SETTINGS};
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(0, dp(10), 0, dp(8));
            IconView ic = new IconView(this, icons[i], t.text2, false);
            item.addView(ic, new LinearLayout.LayoutParams(dp(26), dp(26)));
            TextView lb = Ui.text(this, names[i], 11, t.text2);
            lb.setGravity(Gravity.CENTER);
            lb.setPadding(0, dp(2), 0, 0);
            item.addView(lb);
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showTab(idx);
                }
            });
            bar.addView(item, new LinearLayout.LayoutParams(0, WRAP, 1f));
            tabIcons[i] = ic;
            tabLabels[i] = lb;
        }
        root.addView(bar);
        setContentView(root);

        requestMissingPermissions();
        handleIntent(getIntent());
        showTab(tab);
        openPendingSms();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        out.putString("dial", dialNumber);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleIntent(i);
        showTab(tab);
        openPendingSms();
    }

    @Override
    protected void onResume() {
        showLastCrashIfAny();
        refreshRedial();
        super.onResume();
        if (content != null && tab == 4) showTab(4);
    }

    @Override
    protected void onActivityResult(int rc, int result, Intent data) {
        super.onActivityResult(rc, result, data);
        if (rc == 77) {
            handlePickedContact(result, data);
            return;
        }
        if (rc == 79) {
            if (result == RESULT_OK && data != null) {
                Uri picked = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                SharedPreferences.Editor e = kpPrefs().edit();
                if (picked == null) e.remove("keysound");
                else e.putString("keysound", picked.toString());
                e.apply();
                recreate();
            }
            return;
        }
        if (rc == 78) {
            if (result == RESULT_OK && data != null) {
                Uri picked = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                SharedPreferences.Editor e = getSharedPreferences("ringer", MODE_PRIVATE).edit();
                if (picked == null) e.remove("uri");
                else e.putString("uri", picked.toString());
                e.apply();
                recreate();
            }
            return;
        }
        if (rc == 3 && result == RESULT_OK && data != null && data.getData() != null) {
            final Uri u = data.getData();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final boolean ok = Wallpaper.save(MainActivity.this, u);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (ok) recreate();
                            else Toast.makeText(MainActivity.this, "تصویر قابل استفاده نبود",
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }).start();
        }
    }

    private void handleIntent(Intent i) {
        if (i == null || i.getBooleanExtra("handled", false)) return;
        if (i.hasExtra("open_tab")) {
            tab = i.getIntExtra("open_tab", 0);
            pendingSmsSender = i.getStringExtra("open_sender");
            i.putExtra("handled", true);
            return;
        }
        Uri d = i.getData();
        if (d != null && "tel".equals(d.getScheme())) {
            dialNumber = Uri.decode(d.getSchemeSpecificPart());
            tab = 1;
            i.putExtra("handled", true);
        }
    }

    private void requestMissingPermissions() {
        List<String> need = new ArrayList<>();
        for (String p : PERMS) if (!has(p)) need.add(p);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
    }

    @Override
    public void onRequestPermissionsResult(int rc, String[] perms, int[] results) {
        super.onRequestPermissionsResult(rc, perms, results);
        if (rc == 81) {
            if (has(Manifest.permission.RECEIVE_SMS)) {
                Toast.makeText(this, "دسترسی پیامک فعال شد", Toast.LENGTH_SHORT).show();
                showSmsInbox();
            } else {
                Toast.makeText(this, "بدون دسترسی پیامک، پیامکی دریافت نمی‌شود", Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (rc == 82 && !has(Manifest.permission.WRITE_CALL_LOG)) {
            Toast.makeText(this, "برای پاک شدن علامت تماس از دست رفته، دسترسی تاریخچه‌ی تماس را بدهید",
                    Toast.LENGTH_LONG).show();
        }
        showTab(tab);
        if (pendingCall != null && has(Manifest.permission.CALL_PHONE)) {
            String n = pendingCall;
            pendingCall = null;
            placeCall(n);
        }
    }

    private void showTab(int i) {
        tab = i;
        View focused = getCurrentFocus();
        if (focused != null) {
            focused.clearFocus();
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
        }
        content.removeAllViews();
        View v;
        try {
            switch (i) {
                case 0: v = buildContacts(); break;
                case 1: v = buildKeypad(); break;
                case 2: v = buildRecents(); break;
                case 3: v = buildSmsTab(); break;
                default: v = safeSettings(); break;
            }
            content.addView(v, new FrameLayout.LayoutParams(MATCH, MATCH));
        } catch (Throwable e) {
            // هر خطای ساخت/نمایش تب، برنامه را نمی‌بندد؛ متن خطا روی صفحه می‌آید
            ScrollView esv = new ScrollView(this);
            LinearLayout eb = new LinearLayout(this);
            eb.setOrientation(LinearLayout.VERTICAL);
            eb.setPadding(dp(16), dp(16), dp(16), dp(16));
            StringBuilder sb = new StringBuilder("خطا در نمایش این بخش:\n");
            sb.append(e.getClass().getName()).append("\n").append(e.getMessage()).append("\n");
            StackTraceElement[] st = e.getStackTrace();
            for (int k = 0; k < st.length && k < 8; k++) sb.append(st[k].toString()).append("\n");
            eb.addView(Ui.text(this, sb.toString(), 12, t.text));
            esv.addView(eb);
            content.addView(esv, new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        for (int k = 0; k < 5; k++) {
            boolean sel = k == i;
            tabIcons[k].setStyle(sel ? t.primary : t.text2, sel && t.neon);
            tabLabels[k].setTextColor(sel ? t.primary : t.text2);
            tabLabels[k].setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    // ---------------------------------------------------------------- actions

    private ToneGenerator toneGen;

    /** پخش صدای انتخاب‌شده از گوشی (یک بار، بدون نیاز به فایل جداگانه) */
    private void playCustomKeySound(String uri) {
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioStreamType(AudioManager.STREAM_NOTIFICATION);
            mp.setDataSource(this, Uri.parse(uri));
            mp.prepare();
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer m) {
                    m.release();
                }
            });
            mp.start();
        } catch (Exception ignored) {
        }
    }

    private void launchKeySoundPicker() {
        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
        try {
            startActivityForResult(i, 79);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "انتخاب صدا در این گوشی ممکن نیست", Toast.LENGTH_SHORT).show();
        }
    }

    /** پخش صدای کوتاه برای هر کلید شماره‌گیری، طبق انتخاب کاربر در تنظیمات */
    private void playKeySound(String k) {
        String custom = kpPrefs().getString("keysound", null);
        if (custom != null) {
            playCustomKeySound(custom);
            return;
        }
        int mode = kpPrefs().getInt("sound", 0);
        if (mode == 4) return; // بی‌صدا
        try {
            if (toneGen == null) toneGen = new ToneGenerator(AudioManager.STREAM_MUSIC, 70);
            int code;
            switch (mode) {
                case 1: code = ToneGenerator.TONE_PROP_BEEP; break;
                case 2: code = ToneGenerator.TONE_PROP_ACK; break;
                case 3: code = ToneGenerator.TONE_CDMA_PIP; break;
                default: code = dtmfCode(k); break;
            }
            toneGen.startTone(code, 120);
        } catch (RuntimeException ignored) {
            // بعضی دستگاه‌ها اجازه‌ی تولید صدا را نمی‌دهند
        }
    }

    private static int dtmfCode(String k) {
        switch (k) {
            case "0": return ToneGenerator.TONE_DTMF_0;
            case "1": return ToneGenerator.TONE_DTMF_1;
            case "2": return ToneGenerator.TONE_DTMF_2;
            case "3": return ToneGenerator.TONE_DTMF_3;
            case "4": return ToneGenerator.TONE_DTMF_4;
            case "5": return ToneGenerator.TONE_DTMF_5;
            case "6": return ToneGenerator.TONE_DTMF_6;
            case "7": return ToneGenerator.TONE_DTMF_7;
            case "8": return ToneGenerator.TONE_DTMF_8;
            case "9": return ToneGenerator.TONE_DTMF_9;
            case "*": return ToneGenerator.TONE_DTMF_S;
            default: return ToneGenerator.TONE_DTMF_P;
        }
    }

    private EditText pendingPick;      // فیلد تنظیمات که شماره‌اش پر می‌شود
    private int pendingSpeedDigit = 0; // کلید شماره‌گیر سریع که شماره‌اش ذخیره می‌شود

    /** انتخاب شماره از مخاطبین برای فیلد تنظیمات */
    private void pickContact(final EditText target) {
        pendingPick = target;
        pendingSpeedDigit = 0;
        launchContactPicker();
    }

    /** باز کردن صفحه‌ی مخاطبین گوشی (بدون نیاز به اجازه‌ی جداگانه) */
    /** انتخاب آهنگ زنگ تماس ورودی از فهرست خود گوشی */
    private void launchRingtonePicker(String existing) {
        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                existing == null ? null : Uri.parse(existing));
        try {
            startActivityForResult(i, 78);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "انتخاب آهنگ در این گوشی ممکن نیست", Toast.LENGTH_SHORT).show();
        }
    }

    private void launchContactPicker() {
        Intent i = new Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI);
        i.setType(ContactsContract.Contacts.CONTENT_TYPE);
        try {
            startActivityForResult(i, 77);
        } catch (ActivityNotFoundException e) {
            pendingPick = null;
            pendingSpeedDigit = 0;
            Toast.makeText(this, "برنامه‌ی مخاطبین پیدا نشد", Toast.LENGTH_SHORT).show();
        }
    }

    private void handlePickedContact(int result, Intent data) {
        final EditText target = pendingPick;
        final int digit = pendingSpeedDigit;
        pendingPick = null;
        pendingSpeedDigit = 0;
        if (result != RESULT_OK || data == null || data.getData() == null) return;

        String contactId = null;
        String name = "";
        Cursor cur = null;
        try {
            cur = getContentResolver().query(data.getData(),
                    new String[]{ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME},
                    null, null, null);
            if (cur != null && cur.moveToFirst()) {
                contactId = cur.getString(0);
                String n = cur.getString(1);
                name = n == null ? "" : n;
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        if (contactId == null) {
            Toast.makeText(this, "مخاطب خوانده نشد", Toast.LENGTH_SHORT).show();
            return;
        }

        final java.util.List<String> numbers = new java.util.ArrayList<>();
        Cursor pc = null;
        try {
            pc = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?",
                    new String[]{contactId}, null);
            while (pc != null && pc.moveToNext()) {
                String n = pc.getString(0);
                if (n != null && !n.trim().isEmpty() && !numbers.contains(n.trim())) numbers.add(n.trim());
            }
        } catch (Exception ignored) {
        } finally {
            if (pc != null) pc.close();
        }
        if (numbers.isEmpty()) {
            Toast.makeText(this, "این مخاطب شماره‌ای ندارد", Toast.LENGTH_SHORT).show();
            return;
        }
        final String contactName = name;
        if (numbers.size() == 1) {
            applyPicked(digit, target, numbers.get(0), contactName);
            return;
        }
        final String[] items = numbers.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("کدام شماره؟")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        applyPicked(digit, target, items[which], contactName);
                    }
                })
                .setNegativeButton("انصراف", null)
                .show();
    }

    /** ذخیره‌ی شماره‌ی انتخاب‌شده در خانه‌ی سریع، یا گذاشتن آن در فیلد تنظیمات */
    private void applyPicked(int digit, EditText target, String number, String name) {
        if (digit > 0) {
            speedPrefs().edit().putString("d" + digit, number).putString("d" + digit + "n", name).apply();
            dialNumber = "";
            updateDial();
            Toast.makeText(this, "شماره روی کلید " + digit + " ذخیره شد", Toast.LENGTH_SHORT).show();
        } else if (target != null) {
            target.setText(number);
        }
    }

    private SharedPreferences speedPrefs() {
        return getSharedPreferences("speed", MODE_PRIVATE);
    }

    /** اگر شماره‌گیری به شکل *NN باشد (NN بین ۱ و ۱۰۰)، شماره‌ی خانه‌ی سریع را برمی‌گرداند. */
    /** کد خانه‌ی شماره‌گیری سریع به شکل **NN (NN بین ۱ و ۱۰۰). کدهای دستوری مثل *21# دست‌نخورده می‌مانند. */
    private String speedSlotFromDial(String dial) {
        if (dial == null || !dial.matches("\\*\\*[0-9]{1,3}")) return null;
        int n = Integer.parseInt(dial.substring(2));
        return (n >= 1 && n <= 100) ? String.valueOf(n) : null;
    }

    private static int parseSlot(String v) {
        try {
            int n = Integer.parseInt(v.trim());
            return (n >= 1 && n <= 100) ? n : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private String speedNumber(int digit) {
        return speedPrefs().getString("d" + digit, "");
    }

    /** باز کردن چت واتساپ با شماره (شماره‌ی ایرانی 09… به 989… تبدیل می‌شود). */
    private void openWhatsApp(String number) {
        String digits = number.replaceAll("[^0-9]", "");
        if (digits.startsWith("00")) {
            digits = digits.substring(2);
        } else if (digits.startsWith("0") && digits.length() == 11) {
            digits = "98" + digits.substring(1);
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + digits)));
        } catch (Exception e) {
            Toast.makeText(this, "واتساپ پیدا نشد", Toast.LENGTH_SHORT).show();
        }
    }

    /** تاریخ شمسی همراه با نام روز و ساعت برای فهرست تماس‌ها */
    static String jalaliDateTime(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        int[] j = toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
        return weekdayName(c.get(Calendar.DAY_OF_WEEK)) + " " + j[2] + " " + JALI_MONTHS[j[1] - 1]
                + " " + j[0] + "  " + String.format(Locale.US, "%02d:%02d",
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    private void placeCall(String number) {
        getSharedPreferences("dial", MODE_PRIVATE).edit()
                .putString("num", number).putLong("at", System.currentTimeMillis()).remove("fail").apply();
        if (TextUtils.isEmpty(number)) return;
        if (!has(Manifest.permission.CALL_PHONE)) {
            pendingCall = number;
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, 1);
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number.trim(), null)));
        } catch (Exception e) {
            Toast.makeText(this, "برقراری تماس ممکن نشد", Toast.LENGTH_SHORT).show();
        }
    }

    private void sendSms(String number) {
        try {
            startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))));
        } catch (Exception e) {
            Toast.makeText(this, "برنامه پیامک پیدا نشد", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isDefaultDialer() {
        TelecomManager tm = (TelecomManager) getSystemService(TELECOM_SERVICE);
        return tm != null && getPackageName().equals(tm.getDefaultDialerPackage());
    }

    private void requestDefaultDialer() {
        try {
            Intent i;
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = (RoleManager) getSystemService(ROLE_SERVICE);
                i = rm.createRequestRoleIntent(RoleManager.ROLE_DIALER);
            } else {
                i = new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER);
                i.putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, getPackageName());
            }
            startActivityForResult(i, 2);
        } catch (Exception e) {
            Toast.makeText(this, "این گوشی اجازه تغییر شماره‌گیر را از اینجا نمی‌دهد", Toast.LENGTH_LONG).show();
        }
    }

    private View message(String text, String btn, View.OnClickListener l) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(24), dp(24), dp(24), dp(24));
        TextView tv = Ui.text(this, text, 15, t.text2);
        tv.setGravity(Gravity.CENTER);
        box.addView(tv);
        if (btn != null) {
            TextView b = Ui.pill(this, btn, t.primary, t.onPrimary);
            b.setOnClickListener(l);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(WRAP, WRAP);
            p.topMargin = dp(16);
            box.addView(b, p);
        }
        return box;
    }

    // --------------------------------------------------------------- contacts

    private View buildContacts() {
        if (!has(Manifest.permission.READ_CONTACTS)) {
            return message("برای نمایش مخاطبین، اجازه دسترسی لازم است.", "اجازه دادن",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            requestMissingPermissions();
                        }
                    });
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable sbg = Ui.rect(this, Ui.alpha(t.surface, 0xCC), 26);
        sbg.setStroke(dp(1), Ui.alpha(t.primary, t.neon ? 0xB0 : 0x40));
        searchBox.setBackground(sbg);
        searchBox.addView(new IconView(this, IconView.SEARCH, t.primary, t.neon),
                new LinearLayout.LayoutParams(dp(22), dp(22)));
        EditText search = new EditText(this);
        search.setHint("جستجو در مخاطبین");
        search.setHintTextColor(t.text2);
        search.setTextColor(t.text);
        search.setSingleLine(true);
        search.setBackground(null);
        search.setPadding(dp(10), dp(12), dp(10), dp(12));
        searchBox.addView(search, new LinearLayout.LayoutParams(0, WRAP, 1f));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(MATCH, WRAP);
        sp.setMargins(dp(14), dp(4), dp(14), dp(8));
        box.addView(searchBox, sp);

        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setDividerHeight(0);
        box.addView(lv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        final ContactAdapter ad = new ContactAdapter();
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                ContactUtil.Contact c = (ContactUtil.Contact) ad.getItem(pos);
                placeCall(c.number);
            }
        });

        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<ContactUtil.Contact> l = ContactUtil.loadAll(MainActivity.this);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        ad.setData(l);
                    }
                });
            }
        }).start();

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                ad.filter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable e) {
            }
        });
        return box;
    }

    private static class ContactHolder {
        TextView avatar, name, number, wa, unblock;
        IconView sms;
    }

    private class ContactAdapter extends BaseAdapter {
        private List<ContactUtil.Contact> all = new ArrayList<>();
        private List<ContactUtil.Contact> shown = new ArrayList<>();
        private String q = "";

        void setData(List<ContactUtil.Contact> l) {
            all = l;
            filter(q);
        }

        void filter(String query) {
            q = query == null ? "" : query.trim().toLowerCase();
            String qd = q.replaceAll("[^0-9+]", "");
            List<ContactUtil.Contact> out = new ArrayList<>();
            for (ContactUtil.Contact c : all) {
                boolean ok = q.isEmpty()
                        || c.name.toLowerCase().contains(q)
                        || (!qd.isEmpty() && c.number.replaceAll("[^0-9+]", "").contains(qd));
                if (ok) out.add(c);
            }
            shown = out;
            notifyDataSetChanged();
        }

        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            ContactHolder h;
            if (cv == null) {
                h = new ContactHolder();
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(8), dp(16), dp(8));

                h.avatar = Ui.text(MainActivity.this, "", 18, t.primary);
                h.avatar.setTypeface(null, Typeface.BOLD);
                h.avatar.setGravity(Gravity.CENTER);
                h.avatar.setBackground(Ui.avatarBg(MainActivity.this, t));
                Ui.glowText(h.avatar, t.primary, t);
                row.addView(h.avatar, new LinearLayout.LayoutParams(dp(46), dp(46)));

                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                h.name = Ui.text(MainActivity.this, "", 16, t.text);
                h.name.setSingleLine(true);
                h.name.setEllipsize(TextUtils.TruncateAt.END);
                h.number = Ui.text(MainActivity.this, "", 13, t.text2);
                h.number.setSingleLine(true);
                h.number.setTextDirection(View.TEXT_DIRECTION_LTR);
                col.addView(h.name);
                col.addView(h.number);
                h.unblock = Ui.pill(MainActivity.this, "رفع مسدودی", t.primary, t.onPrimary);
                LinearLayout.LayoutParams ub = new LinearLayout.LayoutParams(WRAP, WRAP);
                ub.topMargin = dp(4);
                col.addView(h.unblock, ub);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, WRAP, 1f);
                cp.setMarginStart(dp(12));
                row.addView(col, cp);

                h.sms = new IconView(MainActivity.this, IconView.CHAT, t.accent, t.neon);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(22), dp(22));
                ip.setMarginStart(dp(8));
                row.addView(h.sms, ip);

                h.wa = Ui.pill(MainActivity.this, "واتساپ", t.primary, t.onPrimary);
                h.wa.setTextSize(10);
                h.wa.setPadding(dp(6), 0, dp(6), 0);
                LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(WRAP, dp(22));
                wp.setMarginStart(dp(8));
                row.addView(h.wa, wp);

                row.setTag(h);
                cv = row;
            } else {
                h = (ContactHolder) cv.getTag();
            }
            final ContactUtil.Contact c = shown.get(pos);
            h.avatar.setText(c.name.isEmpty() ? "#" : c.name.substring(0, 1).toUpperCase());
            h.name.setText(c.name);
            String badge = (c.whatsapp ? "  · واتساپ" : "") + (c.telegram ? "  · تلگرام" : "");
            h.number.setText(c.number + badge);
            h.wa.setVisibility(c.whatsapp ? View.VISIBLE : View.GONE);
            final String conBlockKey = blockedKeyFor(c.number);
            h.unblock.setVisibility(conBlockKey != null ? View.VISIBLE : View.GONE);
            h.unblock.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    unblockNumber(conBlockKey);
                    Toast.makeText(MainActivity.this, "مسدودی برداشته شد", Toast.LENGTH_SHORT).show();
                    ContactAdapter.this.notifyDataSetChanged();
                }
            });
            h.wa.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openWhatsApp(c.number);
                }
            });
            h.sms.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sendSms(c.number);
                }
            });
            return cv;
        }
    }

    // ----------------------------------------------------------------- keypad

    private int[] keyPalette() {
        switch (kpPrefs().getInt("palette", 0)) {
            case 1:
                return new int[]{0xFFFF5252, 0xFFFF9800, 0xFFFFEB3B, 0xFF4CAF50, 0xFF2196F3, 0xFF9C27B0};
            case 2:
                return new int[]{0xFFF8BBD0, 0xFFBBDEFB, 0xFFC8E6C9, 0xFFFFF9C4, 0xFFD1C4E9, 0xFFFFCCBC};
            case 3:
                return new int[]{t.primary, mix(t.primary, t.accent, 0.5f), t.accent};
            default:
                return new int[]{t.primary, t.accent, AppTheme.GREEN, 0xFFFFC107, 0xFFFF4FD8, 0xFF3D8BFF};
        }
    }

    /** اندازه‌ی کلید به دی‌پی: کوچک / متوسط / بزرگ */
    private int kpSizeDp() {
        int[] sizes = {56, 68, 80};
        int i = kpPrefs().getInt("size", 1);
        return sizes[(i < 0 || i > 2) ? 1 : i];
    }

    /** رنگ پس‌زمینه‌ی کلید */
    private int kpBgColor() {
        switch (kpPrefs().getInt("bg", 0)) {
            case 1:
                return 0xFFF4F4F7;
            case 2:
                return mix(t.bg, t.primary, 0.25f);
            case 3:
                return t.surface;
            default:
                return 0xFF1B1B22;
        }
    }

    /** شکل کلید: 0 سه‌بعدی دایره، 1 تخت دایره، 2 مربع گرد سه‌بعدی، 3 قرصی */
    private GradientDrawable keyShape(int rim, int bg) {
        int style = kpPrefs().getInt("style", 0);
        boolean threeD = style == 0 || style == 2;
        GradientDrawable g;
        if (threeD) {
            g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{mix(bg, 0xFFFFFFFF, 0.25f), mix(bg, 0xFF000000, 0.35f)});
        } else {
            g = new GradientDrawable();
            g.setColor(bg);
        }
        if (style == 0 || style == 1) {
            g.setShape(GradientDrawable.OVAL);
        } else {
            g.setShape(GradientDrawable.RECTANGLE);
            g.setCornerRadius(Ui.dp(this, style == 2 ? 18 : kpSizeDp() / 2f));
        }
        g.setStroke(Ui.dp(this, 2), rim);
        return g;
    }

    // ---- تنظیمات صفحه شماره‌گیر (شکل و رنگ) ----
    private SharedPreferences kpPrefs() {
        return getSharedPreferences("keypad", MODE_PRIVATE);
    }

    private boolean kpFlat() {
        return kpPrefs().getInt("style", 0) == 1;
    }

    private boolean kpMono() {
        return kpPrefs().getInt("color", 0) == 1;
    }

    private CharSequence colorize(String s) {
        if (kpMono()) return s;
        SpannableString sp = new SpannableString(s);
        int[] pal = keyPalette();
        for (int i = 0; i < s.length(); i++) {
            sp.setSpan(new ForegroundColorSpan(pal[i % pal.length]), i, i + 1,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sp;
    }

    private void updateDial() {
        if (dialDisplay != null) dialDisplay.setText(colorize(dialNumber));
        refreshUnblock();
        refreshSpeedHint();
        refreshSuggestions();
    }

    /** وقتی شماره تایپ می‌شود، شماره‌های مطابق از دفترچه و تاریخچه‌ی تماس پیشنهاد می‌شوند */
    private void refreshSuggestions() {
        if (suggestBox == null) return;
        suggestBox.removeAllViews();
        String digits = dialNumber.replaceAll("[^0-9]", "");
        if (!dialNumber.matches("[0-9+]{2,}") || digits.length() < 2 || SmsStore.tail(digits) == null) {
            suggestBox.setVisibility(View.GONE);
            return;
        }
        final java.util.LinkedHashMap<String, String[]> found = new java.util.LinkedHashMap<>();
        Cursor cur = null;
        try {
            if (has(Manifest.permission.READ_CONTACTS)) {
                cur = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER,
                                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME},
                        ContactsContract.CommonDataKinds.Phone.NUMBER + " LIKE ?",
                        new String[]{"%" + digits + "%"}, null);
                while (cur != null && cur.moveToNext() && found.size() < 6) {
                    addSuggestion(found, cur.getString(0), cur.getString(1));
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        cur = null;
        try {
            if (has(Manifest.permission.READ_CALL_LOG) && found.size() < 6) {
                cur = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                        new String[]{CallLog.Calls.NUMBER},
                        CallLog.Calls.NUMBER + " LIKE ?", new String[]{"%" + digits + "%"},
                        CallLog.Calls.DATE + " DESC");
                while (cur != null && cur.moveToNext() && found.size() < 6) {
                    addSuggestion(found, cur.getString(0), null);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        if (found.isEmpty()) {
            suggestBox.setVisibility(View.GONE);
            return;
        }
        for (String[] entry : found.values()) {
            final String number = entry[0];
            String label = (entry[1] != null && !entry[1].isEmpty()) ? entry[1] + "  " + number : number;
            TextView pill = Ui.pill(this, label, t.surface, t.text);
            pill.setTextSize(13);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialNumber = number;
                    updateDial();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.setMargins(0, dp(3), 0, dp(3));
            suggestBox.addView(pill, lp);
        }
        suggestBox.setVisibility(View.VISIBLE);
    }

    private void addSuggestion(java.util.Map<String, String[]> found, String number, String name) {
        if (number == null) return;
        String key = SmsStore.tail(number);
        if (key == null) return;
        String[] existing = found.get(key);
        if (existing == null) {
            found.put(key, new String[]{number.trim(), name});
        } else if (existing[1] == null && name != null) {
            existing[1] = name;
        }
    }

    /** شماره‌ی آخرین تماسی که بی‌پاسخ، اشغال یا رد شده (یا null) */
    private String lastUnansweredNumber() {
        if (!has(Manifest.permission.READ_CALL_LOG)) return null;
        Cursor cur = null;
        try {
            cur = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                    new String[]{CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DURATION},
                    null, null, CallLog.Calls.DATE + " DESC");
            if (cur != null && cur.moveToFirst()) {
                String num = cur.getString(0);
                int type = cur.getInt(1);
                long dur = cur.getLong(2);
                boolean failed = type == CallLog.Calls.MISSED_TYPE
                        || type == CallLog.Calls.REJECTED_TYPE
                        || (type == CallLog.Calls.OUTGOING_TYPE && dur == 0);
                if (failed && num != null && !num.isEmpty()) return num;
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        return null;
    }

    private void refreshRedial() {
        if (redialBtn == null) return;
        boolean show = getSharedPreferences("dial", MODE_PRIVATE).getString("fail", null) != null
                || lastUnansweredNumber() != null;
        redialBtn.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void refreshActions() {
        if (smsPickBtn == null) return;
        boolean plain = dialNumber.matches("[0-9+]{2,}");
        smsPickBtn.setVisibility(plain ? View.VISIBLE : View.GONE);
        waPickBtn.setVisibility(plain ? View.VISIBLE : View.GONE);
    }

    private void refreshSpeedHint() {
        refreshActions();
        if (speedHint == null) return;
        String slot = speedSlotFromDial(dialNumber);
        boolean plainNumber = dialNumber.matches("[0-9+]{2,}");
        if (addSpeedBtn != null) addSpeedBtn.setVisibility(plainNumber ? View.VISIBLE : View.GONE);
        if (slot == null) {
            speedHint.setText("");
            if (speedDelBtn != null) speedDelBtn.setVisibility(View.GONE);
            return;
        }
        String n = speedNumber(Integer.parseInt(slot));
        speedHint.setText("خانه‌ی " + slot + ": " + (n.isEmpty() ? "خالی است" : n));
        if (speedDelBtn != null) speedDelBtn.setVisibility(n.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** {نام، شماره‌ی ذخیره‌شده در دفترچه} برای این شماره؛ نام خالی یعنی در مخاطبین نیست */
    private String[] lookupContact(String number) {
        String[] out = {"", number};
        if (number == null || !has(Manifest.permission.READ_CONTACTS)) return out;
        Cursor cur = null;
        try {
            cur = getContentResolver().query(
                    Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                    new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.NUMBER},
                    null, null, null);
            if (cur != null && cur.moveToFirst()) {
                String n = cur.getString(0);
                out[0] = n == null ? "" : n;
                String stored = cur.getString(1);
                if (stored != null && !stored.isEmpty()) out[1] = stored;
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        return out;
    }

    /** نام مخاطبی که این شماره را دارد (رشته‌ی خالی اگر پیدا نشد) */
    /** نام مخاطب (اگر در دفترچه باشد) همراه شماره؛ وگرنه فقط شماره */
    private String contactLabel(String number) {
        String name = lookupDisplayName(number);
        return (name == null || name.isEmpty()) ? number : name + "  " + number;
    }

    private String lookupDisplayName(String number) {
        if (!has(Manifest.permission.READ_CONTACTS)) return "";
        Cursor cur = null;
        try {
            cur = getContentResolver().query(
                    Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                    new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                String n = cur.getString(0);
                return n == null ? "" : n;
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        return "";
    }

    /** باز کردن فرم ذخیره‌ی مخاطب با شماره‌ی تازه‌ذخیره‌شده تا نام آن هم ثبت شود */
    private void openSaveToContacts(String number) {
        Intent i = new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI);
        i.putExtra(ContactsContract.Intents.Insert.PHONE, number);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "برنامه‌ی مخاطبین پیدا نشد", Toast.LENGTH_SHORT).show();
        }
    }

    /** دریافت کد خانه (۱ تا ۱۰۰) و ذخیره‌ی شماره‌ی روی صفحه در همان خانه (افزودن یا تغییر) */
    private void showAddSpeedDialog() {
        final String number = dialNumber;
        final EditText codeField = new EditText(this);
        codeField.setSingleLine(true);
        codeField.setInputType(InputType.TYPE_CLASS_NUMBER);
        codeField.setHint("کد (۱ تا ۱۰۰)");
        codeField.setTextDirection(View.TEXT_DIRECTION_LTR);
        new AlertDialog.Builder(this)
                .setTitle("افزودن به شماره‌گیری سریع")
                .setMessage("شماره: " + number)
                .setView(codeField)
                .setPositiveButton("ذخیره", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int code = parseSlot(codeField.getText().toString());
                        if (code < 1) {
                            Toast.makeText(MainActivity.this, "کد باید بین ۱ تا ۱۰۰ باشد", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        speedPrefs().edit().putString("d" + code, number)
                                .putString("d" + code + "n", lookupDisplayName(number)).apply();
                        dialNumber = "";
                        updateDial();
                        openSaveToContacts(number);
                        Toast.makeText(MainActivity.this, "روی خانه‌ی " + code + " ذخیره شد", Toast.LENGTH_SHORT).show();
                        refreshSpeedHint();
                    }
                })
                .setNegativeButton("انصراف", null)
                .show();
    }


    // ---- مسدودی‌ها (همان داده‌ای که TimedBlock در InCallActivity ذخیره می‌کند) ----
    private SharedPreferences blockPrefs() {
        return getSharedPreferences("timed_blocks", MODE_PRIVATE);
    }

    private java.util.List<String> activeBlocked() {
        java.util.List<String> out = new java.util.ArrayList<>();
        long now = System.currentTimeMillis();
        SharedPreferences p = blockPrefs();
        for (java.util.Map.Entry<String, ?> e : p.getAll().entrySet()) {
            long exp = p.getLong(e.getKey(), 0L);
            if (exp > now) {
                out.add(e.getKey());
            } else {
                p.edit().remove(e.getKey()).apply();
            }
        }
        return out;
    }

    private long expiryOfBlock(String number) {
        return blockPrefs().getLong(number, 0L);
    }

    private void unblockNumber(String number) {
        blockPrefs().edit().remove(number).apply();
    }

    private void unblockAllNumbers() {
        blockPrefs().edit().clear().apply();
    }

    /** اگر شماره‌ی وارد‌شده مسدود باشد، کلید «رفع مسدودی» نمایش داده می‌شود. */
    private String blockedKeyFor(String n) {
        String want = tail(n);
        if (want.isEmpty()) return null;
        for (String k : activeBlocked()) {
            if (want.equals(tail(k))) return k;
        }
        return null;
    }

    private void refreshUnblock() {
        if (unblockBtn == null) return;
        unblockBtn.setVisibility(blockedKeyFor(dialNumber) != null ? View.VISIBLE : View.GONE);
    }

    private static int mix(int a, int b, float f) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - f) + ((b >> 16) & 0xFF) * f);
        int g = (int) (((a >> 8) & 0xFF) * (1 - f) + ((b >> 8) & 0xFF) * f);
        int bl = (int) ((a & 0xFF) * (1 - f) + (b & 0xFF) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** دکمه‌ی سه‌بعدی: گرادیان روشن به تیره + حاشیه‌ی رنگی */
    private GradientDrawable key3d(int color) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{mix(color, 0xFFFFFFFF, 0.35f), mix(color, 0xFF000000, 0.45f)});
        g.setShape(GradientDrawable.OVAL);
        g.setStroke(Ui.dp(this, 2), color);
        return g;
    }

    private String subFor(String k) {
        switch (k) {
            case "2": return "ABC";
            case "3": return "DEF";
            case "4": return "GHI";
            case "5": return "JKL";
            case "6": return "MNO";
            case "7": return "PQRS";
            case "8": return "TUV";
            case "9": return "WXYZ";
            case "0": return "+";
            default: return "";
        }
    }

    private View keyView(final String k, int idx) {
        int[] pal = keyPalette();
        int color = kpMono() ? t.primary : pal[idx % pal.length];
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        v.setBackground(keyShape(color, kpBgColor()));
        TextView d = Ui.text(this, k, 26, color);
        d.setTypeface(null, Typeface.BOLD);
        d.setGravity(Gravity.CENTER);
        if (t.neon) d.setShadowLayer(6f, 0f, 0f, color);
        v.addView(d);
        String sub = subFor(k);
        if (!sub.isEmpty()) {
            TextView s = Ui.text(this, sub, 9, t.text2);
            s.setGravity(Gravity.CENTER);
            v.addView(s);
        }
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                playKeySound(k);
                dialNumber += k;
                updateDial();
            }
        });
        if (k.equals("0")) {
            v.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View view) {
                    dialNumber += "+";
                    updateDial();
                    return true;
                }
            });
        } else if (k.matches("[1-9]")) {
            // شماره‌گیری سریع: نگه‌داشتن کلید، تماس با شماره‌ی ذخیره‌شده‌ی آن کلید
            v.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View view) {
                    String n = speedNumber(k.charAt(0) - '0');
                    if (n.isEmpty()) {
                        pendingSpeedDigit = k.charAt(0) - '0';
                        pendingPick = null;
                        launchContactPicker();
                    } else {
                        placeCall(n);
                    }
                    return true;
                }
            });
        }
        return v;
    }

    private LinearLayout.LayoutParams keyLp() {
        int size = dp(kpSizeDp());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(size, size);
        p.setMargins(dp(8), dp(6), dp(8), dp(6));
        return p;
    }

    private View buildKeypad() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        box.setPadding(dp(16), dp(8), dp(16), dp(16));

        dialDisplay = Ui.text(this, dialNumber, 32, t.text);
        dialDisplay.setGravity(Gravity.CENTER);
        dialDisplay.setSingleLine(true);
        dialDisplay.setEllipsize(TextUtils.TruncateAt.START);
        dialDisplay.setMinHeight(dp(64));
        if (t.neon) dialDisplay.setShadowLayer(6f, 0f, 0f, t.primary);
        updateDial();
        box.addView(dialDisplay, new LinearLayout.LayoutParams(MATCH, WRAP));

        unblockBtn = Ui.pill(this, "رفع مسدودی این شماره", t.primary, t.onPrimary);
        unblockBtn.setVisibility(View.GONE);
        unblockBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String key = blockedKeyFor(dialNumber);
                if (key != null) {
                    unblockNumber(key);
                    Toast.makeText(MainActivity.this, "مسدودی برداشته شد", Toast.LENGTH_SHORT).show();
                }
                refreshUnblock();
            }
        });
        box.addView(unblockBtn, fullTop(6));
        refreshUnblock();

        speedHint = Ui.text(this, "", 15, t.primary);
        speedHint.setGravity(Gravity.CENTER);
        box.addView(speedHint, new LinearLayout.LayoutParams(MATCH, WRAP));

        suggestBox = new LinearLayout(this);
        suggestBox.setOrientation(LinearLayout.VERTICAL);
        suggestBox.setGravity(Gravity.CENTER_HORIZONTAL);
        suggestBox.setVisibility(View.GONE);
        box.addView(suggestBox, new LinearLayout.LayoutParams(MATCH, WRAP));

        speedDelBtn = Ui.pill(this, "حذف خانه", t.surface, t.text);
        speedDelBtn.setVisibility(View.GONE);
        speedDelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String slot = speedSlotFromDial(dialNumber);
                if (slot != null) {
                    speedPrefs().edit().remove("d" + slot).remove("d" + slot + "n").apply();
                    Toast.makeText(MainActivity.this, "خانه‌ی " + slot + " حذف شد", Toast.LENGTH_SHORT).show();
                }
                refreshSpeedHint();
            }
        });

        addSpeedBtn = Ui.pill(this, "ذخیره", t.primary, t.onPrimary);
        addSpeedBtn.setVisibility(View.GONE);
        addSpeedBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddSpeedDialog();
            }
        });

        redialBtn = Ui.pill(this, "تکرار", t.primary, t.onPrimary);
        redialBtn.setVisibility(View.GONE);
        redialBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String n = getSharedPreferences("dial", MODE_PRIVATE).getString("fail", null);
                if (n == null) n = lastUnansweredNumber();
                if (n != null) placeCall(n);
                refreshRedial();
            }
        });
        refreshRedial();
        refreshSpeedHint();

        String[][] keys = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"*", "0", "#"}};
        int keyIdx = 0;
        for (String[] rowKeys : keys) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER);
            for (String k : rowKeys) r.addView(keyView(k, keyIdx++), keyLp());
            box.addView(r);
        }

        LinearLayout last = new LinearLayout(this);
        last.setGravity(Gravity.CENTER);
        addSpeedBtn.setTextSize(12);
        addSpeedBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        LinearLayout saveSlot = new LinearLayout(this);
        saveSlot.setGravity(Gravity.CENTER);
        saveSlot.addView(addSpeedBtn, new LinearLayout.LayoutParams(WRAP, WRAP));
        last.addView(saveSlot, keyLp());

        LinearLayout call = new LinearLayout(this);
        call.setGravity(Gravity.CENTER);
        call.setBackground(keyShape(AppTheme.GREEN, AppTheme.GREEN));
        call.addView(new IconView(this, IconView.PHONE, Color.WHITE, false),
                new LinearLayout.LayoutParams(dp(30), dp(30)));
        call.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String slotNum = speedSlotFromDial(dialNumber);
                if (slotNum != null) {
                    String target = speedNumber(Integer.parseInt(slotNum));
                    if (target.isEmpty()) {
                        pendingSpeedDigit = Integer.parseInt(slotNum);
                        pendingPick = null;
                        launchContactPicker();
                    } else {
                        placeCall(target);
                    }
                } else {
                    placeCall(dialNumber);
                }
            }
        });
        last.addView(call, keyLp());

        LinearLayout back = new LinearLayout(this);
        back.setGravity(Gravity.CENTER);
        back.addView(new IconView(this, IconView.BACK, t.text2, false),
                new LinearLayout.LayoutParams(dp(30), dp(30)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!dialNumber.isEmpty()) {
                    dialNumber = dialNumber.substring(0, dialNumber.length() - 1);
                    updateDial();
                }
            }
        });
        back.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                dialNumber = "";
                updateDial();
                return true;
            }
        });
        last.addView(back, keyLp());
        box.addView(last);

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        smsPickBtn = Ui.pill(this, "پیامک", t.surface, t.text);
        waPickBtn = Ui.pill(this, "واتساپ", t.primary, t.onPrimary);
        for (TextView b : new TextView[]{redialBtn, speedDelBtn, smsPickBtn, waPickBtn}) {
            b.setTextSize(11);
            b.setPadding(dp(8), dp(3), dp(8), dp(3));
            b.setVisibility(View.GONE);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(WRAP, WRAP);
            ap.setMargins(dp(3), dp(4), dp(3), dp(4));
            actions.addView(b, ap);
        }
        smsPickBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String[] found = lookupContact(dialNumber);
                if (found[0].isEmpty()) {
                    Toast.makeText(MainActivity.this,
                            "این شماره در مخاطبین نیست؛ اول آن را ذخیره کنید", Toast.LENGTH_LONG).show();
                    openSaveToContacts(dialNumber);
                } else {
                    sendSms(found[1]);
                }
            }
        });
        waPickBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openWhatsApp(dialNumber);
            }
        });
        box.addView(actions);

        sv.addView(box, new ScrollView.LayoutParams(MATCH, WRAP));
        return sv;
    }

    // ---------------------------------------------------------------- recents

    private static class Recent {
        String number, name;
        int type;
        long date, duration;
    }

    private static class RecentHolder {
        IconView icon;
        TextView title, sub, unblock, rSms, rCall, rHist;
    }

    // ---------------------------------------------------------- گزارش تماس‌ها

    private static final String[] JALI_MONTHS = {
            "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"};

    /** تبدیل تاریخ میلادی به شمسی: {سال، ماه، روز} */
    static int[] toJalali(int gy, int gm, int gd) {
        int[] gdm = {0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334};
        int gy2 = gm > 2 ? gy + 1 : gy;
        int days = 355666 + (365 * gy) + ((gy2 + 3) / 4) - ((gy2 + 99) / 100)
                + ((gy2 + 399) / 400) + gd + gdm[gm - 1];
        int jy = -1595 + (33 * (days / 12053));
        days %= 12053;
        jy += 4 * (days / 1461);
        days %= 1461;
        if (days > 365) {
            jy += (days - 1) / 365;
            days = (days - 1) % 365;
        }
        int jm, jd;
        if (days < 186) {
            jm = 1 + days / 31;
            jd = 1 + (days % 31);
        } else {
            jm = 7 + (days - 186) / 30;
            jd = 1 + ((days - 186) % 30);
        }
        return new int[]{jy, jm, jd};
    }

    private static String weekdayName(int calDayOfWeek) {
        // Calendar: SUNDAY=1 ... SATURDAY=7
        String[] names = {"", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه", "شنبه"};
        return names[calDayOfWeek];
    }

    private static class DayStat {
        int jy, jm, jd;
        String weekday = "";
        int incoming, outgoing, missed;
        long seconds;
    }

    private static String fmtDuration(long sec) {
        long h = sec / 3600, m = (sec % 3600) / 60, x = sec % 60;
        return String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, x);
    }

    private void showCallReport(final List<Recent> source, final String title) {
        if (!has(Manifest.permission.READ_CALL_LOG)) {
            requestMissingPermissions();
            return;
        }
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(10), dp(14), dp(14));
        box.addView(Ui.text(this, "در حال بارگذاری…", 15, t.text2));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(sv)
                .setPositiveButton("بستن", null)
                .create();
        dlg.show();

        new Thread(new Runnable() {
            @Override
            public void run() {
                final TreeMap<Long, DayStat> days = new TreeMap<>(Collections.reverseOrder());
                Cursor cur = null;
                try {
                    if (source != null) {
                        android.database.MatrixCursor mc = new android.database.MatrixCursor(
                                new String[]{CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION});
                        for (Recent r : source) mc.addRow(new Object[]{r.type, r.date, r.duration});
                        cur = mc;
                    } else {
                        cur = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                                new String[]{CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION},
                                null, null, CallLog.Calls.DATE + " DESC");
                    }
                    Calendar cal = Calendar.getInstance();
                    while (cur != null && cur.moveToNext()) {
                        int type = cur.getInt(0);
                        long date = cur.getLong(1);
                        long dur = cur.getLong(2);
                        cal.setTimeInMillis(date);
                        int[] j = toJalali(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1,
                                cal.get(Calendar.DAY_OF_MONTH));
                        long key = j[0] * 10000L + j[1] * 100L + j[2];
                        DayStat ds = days.get(key);
                        if (ds == null) {
                            ds = new DayStat();
                            ds.jy = j[0];
                            ds.jm = j[1];
                            ds.jd = j[2];
                            ds.weekday = weekdayName(cal.get(Calendar.DAY_OF_WEEK));
                            days.put(key, ds);
                        }
                        // 1=ورودی، 2=خروجی، 3=بی‌پاسخ، 5=رد شده، 6=مسدود
                        if (type == CallLog.Calls.INCOMING_TYPE) ds.incoming++;
                        else if (type == CallLog.Calls.OUTGOING_TYPE) ds.outgoing++;
                        else ds.missed++;
                        ds.seconds += dur;
                    }
                } catch (Exception ignored) {
                } finally {
                    if (cur != null) cur.close();
                }

                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        box.removeAllViews();
                        if (days.isEmpty()) {
                            box.addView(Ui.text(MainActivity.this, "هیچ تماسی ثبت نشده است.", 15, t.text2));
                            return;
                        }
                        int tIn = 0, tOut = 0, tMiss = 0;
                        long tSec = 0;
                        for (DayStat ds : days.values()) {
                            tIn += ds.incoming;
                            tOut += ds.outgoing;
                            tMiss += ds.missed;
                            tSec += ds.seconds;
                            TextView row = Ui.text(MainActivity.this,
                                    ds.weekday + "  " + ds.jd + " " + JALI_MONTHS[ds.jm - 1] + " " + ds.jy
                                            + "\n"
                                            + "ورودی: " + ds.incoming
                                            + "   خروجی: " + ds.outgoing
                                            + "   بی‌پاسخ: " + ds.missed
                                            + "\nمدت مکالمه: " + fmtDuration(ds.seconds),
                                    14, t.text);
                            row.setPadding(dp(12), dp(10), dp(12), dp(10));
                            row.setBackground(Ui.rect(MainActivity.this, Ui.alpha(t.surface, 0xCC), 12));
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            lp.topMargin = dp(8);
                            box.addView(row, lp);
                        }
                        TextView total = Ui.text(MainActivity.this,
                                "جمع کل — ورودی: " + tIn + "   خروجی: " + tOut
                                        + "   بی‌پاسخ: " + tMiss + "\nمدت مکالمه: " + fmtDuration(tSec),
                                15, t.primary);
                        total.setPadding(0, dp(12), 0, 0);
                        box.addView(total);
                    }
                });
            }
        }).start();
    }

    private static String tail(String n) {
        String d = n.replaceAll("[^0-9]", "");
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    private View buildRecents() {
        markCallsRead();
        if (!has(Manifest.permission.READ_CALL_LOG)) {
            return message("برای نمایش تاریخچه تماس‌ها، اجازه دسترسی لازم است.", "اجازه دادن",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            requestMissingPermissions();
                        }
                    });
        }
        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setDividerHeight(0);
        final RecentAdapter ad = new RecentAdapter();
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                Recent r = (Recent) ad.getItem(pos);
                placeCall(r.number);
            }
        });

        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Recent> out = new ArrayList<>();
                Map<String, String> names = new HashMap<>();
                if (has(Manifest.permission.READ_CONTACTS)) {
                    for (ContactUtil.Contact c : ContactUtil.loadAll(MainActivity.this)) {
                        names.put(tail(c.number), c.name);
                    }
                }
                Cursor cur = null;
                try {
                    cur = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                            new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME,
                                    CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION},
                            null, null, CallLog.Calls.DATE + " DESC");
                    while (cur != null && cur.moveToNext() && out.size() < 200) {
                        Recent r = new Recent();
                        r.number = cur.getString(0);
                        String cn = cur.getString(1);
                        r.type = cur.getInt(2);
                        r.date = cur.getLong(3);
                        r.duration = cur.getLong(4);
                        if (!TextUtils.isEmpty(cn)) r.name = cn;
                        else if (!TextUtils.isEmpty(r.number)) r.name = names.get(tail(r.number));
                        out.add(r);
                    }
                } catch (Exception ignored) {
                } finally {
                    if (cur != null) cur.close();
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        ad.setData(out);
                    }
                });
            }
        }).start();
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        TextView rep = Ui.pill(this, "گزارش تماس‌ها به تفکیک روز", t.primary, t.onPrimary);
        rep.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ad.isFiltered()) {
                    showCallReport(ad.current(), "گزارش تماس‌های جستجوشده");
                } else {
                    showCallReport(null, "گزارش تماس‌ها");
                }
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(WRAP, WRAP);
        rp.gravity = Gravity.CENTER_HORIZONTAL;
        rp.setMargins(dp(14), dp(8), dp(14), dp(8));
        wrap.addView(rep, rp);
        TextView smsOpen = Ui.pill(this, "💬 پیامک‌ها", t.primary, t.onPrimary);
        smsOpen.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSmsInbox();
            }
        });
        LinearLayout.LayoutParams soP = new LinearLayout.LayoutParams(WRAP, WRAP);
        soP.gravity = Gravity.CENTER_HORIZONTAL;
        soP.setMargins(dp(14), dp(8), dp(14), 0);
        wrap.addView(smsOpen, soP);

        final EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("جستجوی نام یا شماره");
        search.setTextColor(t.text);
        search.setHintTextColor(t.text2);
        search.setBackground(Ui.rect(this, Ui.alpha(t.surface, 0xCC), 12));
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(MATCH, WRAP);
        sp.setMargins(dp(14), dp(4), dp(14), dp(6));
        wrap.addView(search, sp);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void onTextChanged(CharSequence a, int b, int c, int d) { }
            @Override
            public void afterTextChanged(android.text.Editable e) {
                ad.filter(e.toString());
            }
        });
        wrap.addView(lv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        return wrap;
    }

    private class RecentAdapter extends BaseAdapter {
        private List<Recent> all = new ArrayList<>();
        private List<Recent> data = new ArrayList<>();
        private String query = "";
        private final SimpleDateFormat fmt = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault());

        void setData(List<Recent> l) {
            all = l;
            applyFilter();
        }

        List<Recent> current() {
            return data;
        }

        boolean isFiltered() {
            return !query.isEmpty();
        }

        /** فیلتر بر اساس نام یا شماره */
        void filter(String q) {
            query = q == null ? "" : q.trim();
            applyFilter();
        }

        private void applyFilter() {
            String q = query.toLowerCase(Locale.getDefault());
            if (q.isEmpty()) {
                data = all;
            } else {
                List<Recent> out = new ArrayList<>();
                for (Recent r : all) {
                    String nm = r.name == null ? "" : r.name.toLowerCase(Locale.getDefault());
                    String num = r.number == null ? "" : r.number;
                    if (nm.contains(q) || num.contains(q)) out.add(r);
                }
                data = out;
            }
            notifyDataSetChanged();
        }

        @Override public int getCount() { return data.size(); }
        @Override public Object getItem(int i) { return data.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            RecentHolder h;
            if (cv == null) {
                h = new RecentHolder();
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(10), dp(16), dp(10));

                h.icon = new IconView(MainActivity.this, IconView.PHONE, t.primary, t.neon);
                row.addView(h.icon, new LinearLayout.LayoutParams(dp(26), dp(26)));

                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                h.title = Ui.text(MainActivity.this, "", 16, t.text);
                h.title.setSingleLine(true);
                h.title.setEllipsize(TextUtils.TruncateAt.END);
                h.sub = Ui.text(MainActivity.this, "", 13, t.text2);
                h.sub.setSingleLine(true);
                col.addView(h.title);
                col.addView(h.sub);
                LinearLayout itemRow = new LinearLayout(MainActivity.this);
                itemRow.setGravity(Gravity.START);
                h.rSms = Ui.pill(MainActivity.this, "پیامک", t.surface, t.text);
                h.rCall = Ui.pill(MainActivity.this, "تماس", t.primary, t.onPrimary);
                for (TextView b : new TextView[]{h.rSms, h.rCall}) {
                    b.setTextSize(11);
                    b.setPadding(dp(8), dp(3), dp(8), dp(3));
                    LinearLayout.LayoutParams ip2 = new LinearLayout.LayoutParams(WRAP, WRAP);
                    ip2.setMargins(0, dp(4), dp(6), 0);
                    itemRow.addView(b, ip2);
                }
                h.rHist = Ui.pill(MainActivity.this, "سوابق", t.surface, t.text);
                h.rHist.setTextSize(11);
                h.rHist.setPadding(dp(8), dp(3), dp(8), dp(3));
                LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(WRAP, WRAP);
                hp.setMargins(0, dp(4), dp(6), 0);
                itemRow.addView(h.rHist, hp);
                col.addView(itemRow);
                h.unblock = Ui.pill(MainActivity.this, "رفع مسدودی", t.primary, t.onPrimary);
                LinearLayout.LayoutParams ub = new LinearLayout.LayoutParams(WRAP, WRAP);
                ub.topMargin = dp(4);
                col.addView(h.unblock, ub);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, WRAP, 1f);
                cp.setMarginStart(dp(12));
                row.addView(col, cp);

                row.setTag(h);
                cv = row;
            } else {
                h = (RecentHolder) cv.getTag();
            }
            Recent r = data.get(pos);
            boolean missed = r.type == 3 || r.type == 5;
            String title = !TextUtils.isEmpty(r.name) ? r.name
                    : (!TextUtils.isEmpty(r.number) ? r.number : "ناشناس");
            String typeLabel;
            switch (r.type) {
                case 1: typeLabel = "ورودی"; break;
                case 2: typeLabel = "خروجی"; break;
                case 3: typeLabel = "از دست رفته"; break;
                case 5: typeLabel = "رد شده"; break;
                default: typeLabel = "";
            }
            String sub = typeLabel + " • " + jalaliDateTime(r.date);
            if (r.duration > 0) {
                sub += String.format(Locale.US, " • %d:%02d", r.duration / 60, r.duration % 60);
            }
            int ic = missed ? AppTheme.RED : (r.type == 2 ? t.primary : AppTheme.GREEN);
            h.icon.setStyle(ic, t.neon);
            h.title.setText(title);
            h.title.setTextColor(missed ? AppTheme.RED : t.text);
            h.sub.setText(sub);
            final String recNum = r.number;
            h.rSms.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (recNum != null && !recNum.isEmpty()) sendSms(lookupContact(recNum)[1]);
                }
            });
            h.rHist.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (recNum != null && !recNum.isEmpty()) showNumberHistory(recNum);
                }
            });
            h.rCall.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (recNum != null && !recNum.isEmpty()) placeCall(recNum);
                }
            });
            final String recBlockKey = r.number == null ? null : blockedKeyFor(r.number);
            h.unblock.setVisibility(recBlockKey != null ? View.VISIBLE : View.GONE);
            h.unblock.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    unblockNumber(recBlockKey);
                    Toast.makeText(MainActivity.this, "مسدودی برداشته شد", Toast.LENGTH_SHORT).show();
                    RecentAdapter.this.notifyDataSetChanged();
                }
            });
            return cv;
        }
    }

    // --------------------------------------------------------------- settings

    private TextView header(String s) {
        TextView tv = Ui.text(this, s, 16, t.primary);
        tv.setTypeface(null, Typeface.BOLD);
        Ui.glowText(tv, t.primary, t);
        tv.setPadding(0, dp(20), 0, dp(8));
        return tv;
    }

    private LinearLayout.LayoutParams fullTop(int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, WRAP);
        p.topMargin = dp(topDp);
        return p;
    }

    private static final int[] SWATCHES = {
            0xFF000000, 0xFF0A0420, 0xFF121212, 0xFF202124, 0xFF1A237E, 0xFF14001F, 0xFF0D1B2A, 0xFF1B3324,
            0xFFFFFFFF, 0xFFF1F3F4, 0xFFFCE4EC, 0xFFFFF8E1, 0xFFE3F2FD, 0xFFEDE7F6, 0xFFE8F5E9, 0xFFEFEBE9,
            0xFF00F0FF, 0xFF1A73E8, 0xFF2E9E4F, 0xFF8AB4F8, 0xFFBB86FC, 0xFFFF2BD6, 0xFFFF4FD8, 0xFFFF9A3C,
            0xFFFFE600, 0xFFFF3CAC, 0xFF39FF14, 0xFF26C6DA, 0xFFFF7043, 0xFFD81B60, 0xFFD93025, 0xFF6A1B9A};

    /** ردیف‌های رنگ برای یک نقش (0 پس‌زمینه، 1 اصلی، 2 تأکید، 3 متن) */
    private LinearLayout swatchGrid(final int role, final int selected) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int r = 0; r < SWATCHES.length / 8; r++) {
            LinearLayout line = new LinearLayout(this);
            for (int i = 0; i < 8; i++) {
                final int color = SWATCHES[r * 8 + i];
                boolean sel = color == selected;
                View sw = new View(this);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(color);
                g.setStroke(dp(sel ? 3 : 1), sel ? t.primary : Ui.alpha(t.text2, 0x80));
                sw.setBackground(g);
                sw.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AppTheme.setRole(MainActivity.this, role, color);
                        recreate();
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(30), 1f);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                line.addView(sw, lp);
            }
            grid.addView(line);
        }
        return grid;
    }

    private String pendingSmsSender;  // فرستنده‌ای که باید مستقیم باز شود (از اعلان)

    private void openPendingSms() {
        if (pendingSmsSender == null) return;
        String sender = pendingSmsSender;
        pendingSmsSender = null;
        showSmsThread(sender);
    }

    private AlertDialog smsDialog;   // پنجره‌ی پیامک‌ها؛ بعد از هر تغییر بازسازی می‌شود

    /** هر خطای کشنده را در حافظه ذخیره می‌کند تا دفعه‌ی بعد نشان داده شود */
    private void installCrashRecorder() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable ex) {
                try {
                    StringWriter sw = new StringWriter();
                    ex.printStackTrace(new PrintWriter(sw));
                    getSharedPreferences("crash", MODE_PRIVATE).edit()
                            .putString("last", sw.toString()).apply();
                } catch (Throwable ignored) {
                }
                if (previous != null) previous.uncaughtException(thread, ex);
            }
        });
    }

    private void showLastCrashIfAny() {
        SharedPreferences cp = getSharedPreferences("crash", MODE_PRIVATE);
        String last = cp.getString("last", null);
        if (last == null) return;
        cp.edit().remove("last").apply();
        TextView tv = Ui.text(this, last, 11, t.text);
        ScrollView sv = new ScrollView(this);
        sv.setPadding(dp(12), dp(8), dp(12), dp(8));
        sv.addView(tv);
        new AlertDialog.Builder(this)
                .setTitle("گزارش خطای قبلی (این متن را بفرستید)")
                .setView(sv)
                .setPositiveButton("باشه", null)
                .show();
    }

    /** سوابق یک شماره: تماس‌ها و پیامک‌ها با زمان دقیق، جدیدترین اول */
    private void showNumberHistory(String number) {
        final java.util.List<Object[]> events = new java.util.ArrayList<>();
        String key = SmsStore.tail(number);
        if (key == null) return;
        if (has(Manifest.permission.READ_CALL_LOG)) {
            Cursor cur = null;
            try {
                cur = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                        new String[]{CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION},
                        null, null, CallLog.Calls.DATE + " DESC");
                while (cur != null && cur.moveToNext()) {
                    if (!key.equals(SmsStore.tail(cur.getString(0)))) continue;
                    int type = cur.getInt(1);
                    String kind = type == CallLog.Calls.INCOMING_TYPE ? "تماس ورودی"
                            : type == CallLog.Calls.OUTGOING_TYPE ? "تماس خروجی"
                            : "تماس بی‌پاسخ";
                    long dur = cur.getLong(3);
                    String info = kind + (dur > 0 ? " (" + fmtDuration(dur) + ")" : "");
                    events.add(new Object[]{cur.getLong(2), info});
                }
            } catch (Exception ignored) {
            } finally {
                if (cur != null) cur.close();
            }
        }
        JSONArray arr = SmsStore.inbox(this);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null || !key.equals(SmsStore.tail(o.optString("s")))) continue;
            events.add(new Object[]{o.optLong("t"), "پیامک: " + o.optString("b")});
        }
        java.util.Collections.sort(events, new java.util.Comparator<Object[]>() {
            @Override
            public int compare(Object[] a, Object[] b) {
                return Long.compare((Long) b[0], (Long) a[0]);
            }
        });

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(10), dp(14), dp(14));
        if (events.isEmpty()) {
            box.addView(Ui.text(this, "برای این شماره سابقه‌ای نیست.", 15, t.text2));
        }
        for (Object[] e : events) {
            TextView row = Ui.text(this, jalaliDateTime((Long) e[0]) + "\n" + e[1], 14, t.text);
            row.setPadding(dp(12), dp(8), dp(12), dp(8));
            row.setBackground(Ui.rect(this, Ui.alpha(t.surface, 0xCC), 12));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MATCH, WRAP);
            rp.topMargin = dp(8);
            box.addView(row, rp);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("سوابق " + number)
                .setView(sv)
                .setPositiveButton("بستن", null)
                .show();
    }

    /** پیام درست بر اساس نتیجه‌ی واقعی حذف */
    private void deleteResultToast(int removed) {
        if (removed > 0) {
            Toast.makeText(this, "حذف شد (" + removed + " پیام)", Toast.LENGTH_SHORT).show();
        } else if (!SmsStore.isDefault(this)) {
            Toast.makeText(this, "حذف انجام نشد: اول دکمه‌ی «تنظیم به‌عنوان پیامک‌رسان پیش‌فرض» را بزنید",
                    Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "حذف انجام نشد؛ اجازه‌ی نوشتن پیامک را بدهید", Toast.LENGTH_LONG).show();
            requestPermissions(new String[]{"android.permission.WRITE_SMS"}, 86);
        }
        showSmsInbox();
    }

    /** درخواست تبدیل برنامه به پیامک‌رسان پیش‌فرض (لازم برای دریافت و حذف واقعی پیامک) */
    private void requestDefaultSms() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                android.app.role.RoleManager rm = (android.app.role.RoleManager) getSystemService(ROLE_SERVICE);
                if (rm != null && !rm.isRoleHeld(android.app.role.RoleManager.ROLE_SMS)) {
                    startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_SMS), 83);
                } else {
                    Toast.makeText(this, "این برنامه از قبل پیامک‌رسان پیش‌فرض است", Toast.LENGTH_SHORT).show();
                }
            } else {
                Intent i = new Intent(android.provider.Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT);
                i.putExtra(android.provider.Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, getPackageName());
                startActivity(i);
            }
        } catch (Exception e) {
            Toast.makeText(this, "تغییر پیامک‌رسان پیش‌فرض ممکن نشد", Toast.LENGTH_SHORT).show();
        }
    }

    /** آیا این برنامه دسترسی به اعلان‌ها را دارد؟ */
    private boolean isNotifListenerEnabled() {
        String flat = android.provider.Settings.Secure.getString(
                getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(getPackageName());
    }

    private void openAppSettings() {
        Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()));
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "تنظیمات برنامه پیدا نشد", Toast.LENGTH_SHORT).show();
        }
    }

    /** کلید یکسان برای یک شماره (آخرین ۹ رقم) تا قالب‌های مختلف یک فرستنده را یکی کند */
    private static String senderKey(String n) {
        if (n == null) return "";
        String d = n.replaceAll("[^0-9]", "");
        if (d.isEmpty()) return n;
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    /** فهرست فرستنده‌ها: هر فرستنده یک خط، با تعداد پیامک؛ با لمس، پیامک‌های او باز می‌شود */
    /** فهرست پیامک‌ها به‌صورت یک نما؛ هم برای تب «پیامک» و هم برای پنجره‌ها */
    /** ردیف‌های فرستنده‌ها در فهرست، فیلترشده با متن جستجو (نام، شماره یا متن پیام) */
    private void fillSenderRows(final LinearLayout list, final String query) {
        list.removeAllViews();
        final String q = query == null ? "" : query.trim().toLowerCase(Locale.getDefault());
        final JSONArray arr = SmsStore.inbox(this);
        final java.util.LinkedHashMap<String, String> senderOf = new java.util.LinkedHashMap<>();
        final java.util.LinkedHashMap<String, Integer> countOf = new java.util.LinkedHashMap<>();
        final java.util.LinkedHashMap<String, String> lastBody = new java.util.LinkedHashMap<>();
        final java.util.LinkedHashMap<String, Long> lastTime = new java.util.LinkedHashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String sender = o.optString("s");
            if (SmsStore.isBlocked(MainActivity.this, sender)) continue; // مسدودها جدا نشان داده می‌شوند
            if (!q.isEmpty() && !sender.toLowerCase().contains(q)
                    && !o.optString("b").toLowerCase().contains(q)) continue;
            String key = senderKey(sender);
            if (!senderOf.containsKey(key)) {
                senderOf.put(key, sender);
                countOf.put(key, 0);
                lastBody.put(key, o.optString("b"));
                lastTime.put(key, o.optLong("t"));
            }
            countOf.put(key, countOf.get(key) + 1);
        }

        if (senderOf.isEmpty()) {
            list.addView(Ui.text(this, q.isEmpty() ? "هنوز پیامکی دریافت نشده است." : "نتیجه‌ای پیدا نشد.", 15, t.text2));
        }
        for (final String key : senderOf.keySet()) {
            final String sender = senderOf.get(key);
            boolean blocked = SmsStore.isBlocked(this, sender);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(Ui.rect(this, Ui.alpha(t.surface, 0xCC), 12));
            String shown = contactLabel(sender);
            TextView head = Ui.text(this, shown + "  (" + countOf.get(key) + " پیام)"
                    + (blocked ? "  • مسدود" : ""), 15, t.primary);
            TextView last = Ui.text(this, lastBody.get(key), 13, t.text2);
            last.setMaxLines(1);
            row.addView(head);
            row.addView(last);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showSmsThread(sender);
                }
            });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MATCH, WRAP);
            rp.topMargin = dp(8);
            list.addView(row, rp);
        }

        java.util.LinkedHashMap<String, String> blockedSenders = new java.util.LinkedHashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String sd = o.optString("s");
            if (SmsStore.isBlocked(MainActivity.this, sd) && !blockedSenders.containsKey(SmsStore.tail(sd))) {
                blockedSenders.put(SmsStore.tail(sd), sd);
            }
        }
        if (!blockedSenders.isEmpty()) {
            list.addView(Ui.text(MainActivity.this, "مسدودها", 15, t.primary), fullTop(12));
            for (final String bs : blockedSenders.values()) {
                LinearLayout brow = new LinearLayout(MainActivity.this);
                brow.setGravity(Gravity.CENTER_VERTICAL);
                brow.setPadding(dp(12), dp(8), dp(12), dp(8));
                brow.setBackground(Ui.rect(MainActivity.this, Ui.alpha(t.surface, 0xCC), 12));
                brow.addView(Ui.text(MainActivity.this, bs, 14, t.text), new LinearLayout.LayoutParams(0, WRAP, 1f));
                TextView unb = Ui.pill(MainActivity.this, "رفع مسدودی", t.primary, t.onPrimary);
                unb.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        SmsStore.setBlocked(MainActivity.this, bs, false);
                        fillSenderRows(list, query);
                    }
                });
                brow.addView(unb, new LinearLayout.LayoutParams(WRAP, WRAP));
                list.addView(brow, fullTop(6));
            }
        }
    }

    private View buildSmsTab() {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(10), dp(14), dp(14));
        TextView compose = Ui.pill(this, "✏ نوشتن پیامک جدید", t.primary, t.onPrimary);
        compose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SmsSendActivity.class));
            }
        });
        box.addView(compose, fullTop(4));
        if (!SmsStore.isDefault(this)) {
            box.addView(Ui.text(this,
                    "برای حذف و مسدود کردن واقعی پیامک، باید این برنامه پیامک‌رسان پیش‌فرض باشد.",
                    14, t.primary));
        }
        if (!has(Manifest.permission.RECEIVE_SMS) || !has(Manifest.permission.SEND_SMS)
                || !has(Manifest.permission.READ_SMS)) {
            box.addView(Ui.text(this,
                    "دسترسی پیامک داده نشده است. برای دیدن و مسدود کردن پیامک‌ها باید دسترسی را فعال کنید.",
                    14, t.text2));
            TextView give = Ui.pill(this, "دادن دسترسی پیامک", t.primary, t.onPrimary);
            give.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS,
                            Manifest.permission.SEND_SMS, "android.permission.WRITE_SMS"}, 81);
                }
            });
            box.addView(give, fullTop(6));
            TextView settingsBtn = Ui.pill(this, "باز کردن تنظیمات برنامه", t.surface, t.text);
            settingsBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openAppSettings();
                }
            });
            box.addView(settingsBtn, fullTop(6));
        }
        TextView defSms = Ui.pill(this, "تنظیم به‌عنوان پیامک‌رسان پیش‌فرض", t.primary, t.onPrimary);
        defSms.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestDefaultSms();
            }
        });
        box.addView(defSms, fullTop(6));
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        fillSenderRows(list, "");

        EditText searchBox = new EditText(this);
        searchBox.setSingleLine(true);
        searchBox.setHint("جستجو در نام، شماره یا متن پیامک");
        searchBox.setTextColor(t.text);
        searchBox.setHintTextColor(t.text2);
        searchBox.setBackground(Ui.rect(this, Ui.alpha(t.surface, 0xCC), 12));
        searchBox.setPadding(dp(12), dp(8), dp(12), dp(8));
        box.addView(searchBox, fullTop(8));
        searchBox.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void onTextChanged(CharSequence a, int b, int c, int d) { }
            @Override
            public void afterTextChanged(android.text.Editable e) {
                fillSenderRows(list, e.toString());
            }
        });
        box.addView(list, new LinearLayout.LayoutParams(MATCH, WRAP));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        return sv;
    }

    private void showSmsInbox() {
        if (smsDialog != null) smsDialog.dismiss();
        if (tab == 3) {
            showTab(3);
            return;
        }
        smsDialog = new AlertDialog.Builder(this)
                .setTitle("پیامک‌ها بر اساس فرستنده")
                .setView(buildSmsTab())
                .setPositiveButton("بستن", null)
                .create();
        smsDialog.show();
    }

    /** پیامک‌های یک فرستنده با دکمه‌ی مسدود/رفع مسدودی */
    private void showSmsThread(final String sender) {
        if (smsDialog != null) smsDialog.dismiss();
        final String key = senderKey(sender);
        final boolean blocked = SmsStore.isBlocked(this, sender);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(10), dp(14), dp(14));

        box.addView(Ui.text(this, contactLabel(sender), 18, t.primary), fullTop(4));
        LinearLayout actRow = new LinearLayout(this);
        actRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView act = Ui.pill(this, blocked ? "رفع مسدودی" : "مسدود کردن این فرستنده",
                blocked ? t.surface : t.primary, blocked ? t.text : t.onPrimary);
        act.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SmsStore.setBlocked(MainActivity.this, sender, !blocked);
                Toast.makeText(MainActivity.this,
                        !blocked ? "فرستنده مسدود شد" : "مسدودی برداشته شد", Toast.LENGTH_SHORT).show();
                showSmsThread(sender);
            }
        });
        actRow.addView(act, new LinearLayout.LayoutParams(WRAP, WRAP));
        TextView delBtn = Ui.pill(this, "🗑 حذف", t.surface, t.text);
        delBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int n = SmsStore.deleteFrom(MainActivity.this, sender);
                deleteResultToast(n);
                showSmsInbox();
            }
        });
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(WRAP, WRAP);
        dp2.setMarginStart(dp(8));
        actRow.addView(delBtn, dp2);
        TextView reply = Ui.pill(this, "✉ پاسخ", t.primary, t.onPrimary);
        reply.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SmsSendActivity.class).putExtra("number", sender));
            }
        });
        LinearLayout.LayoutParams rp2 = new LinearLayout.LayoutParams(WRAP, WRAP);
        rp2.setMarginStart(dp(8));
        actRow.addView(reply, rp2);
        TextView callBtn = Ui.pill(this, "📞 تماس", t.primary, t.onPrimary);
        callBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                placeCall(sender);
            }
        });
        LinearLayout.LayoutParams cp2 = new LinearLayout.LayoutParams(WRAP, WRAP);
        cp2.setMarginStart(dp(8));
        actRow.addView(callBtn, cp2);
        box.addView(actRow, new LinearLayout.LayoutParams(MATCH, WRAP));
        box.addView(Ui.text(this,
                blocked ? "وضعیت: مسدود (پیامک‌های جدید این فرستنده پنهان می‌شوند)" : "وضعیت: باز",
                13, t.text2));

        JSONArray arr = SmsStore.inbox(this);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null || !key.equals(senderKey(o.optString("s")))) continue;
            final long msgTime = o.optLong("t");
            final String msgSender = o.optString("s");
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(12), dp(8), dp(12), dp(8));
            row.setBackground(Ui.rect(this, Ui.alpha(t.surface, 0xCC), 12));
            row.addView(Ui.text(this, jalaliDateTime(o.optLong("t")), 12, t.text2));
            TextView msgText = Ui.text(this, o.optString("b"), 15, t.text);
            msgText.setTextIsSelectable(true);
            msgText.setLinkTextColor(t.primary);
            // لینک‌ها و آدرس‌های داخل پیامک قابل لمس و باز شدن باشند
            android.text.util.Linkify.addLinks(msgText,
                    android.text.util.Linkify.WEB_URLS | android.text.util.Linkify.PHONE_NUMBERS
                            | android.text.util.Linkify.EMAIL_ADDRESSES);
            msgText.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
            row.addView(msgText);
            TextView oneDel = Ui.pill(this, "🗑 حذف این پیام", t.surface, t.text);
            oneDel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    int n = SmsStore.deleteOne(MainActivity.this, msgSender, msgTime);
                    deleteResultToast(n);
                    showSmsThread(sender);
                }
            });
            row.addView(oneDel, new LinearLayout.LayoutParams(WRAP, WRAP));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MATCH, WRAP);
            rp.topMargin = dp(8);
            box.addView(row, rp);
        }

        ScrollView sv = new ScrollView(this);
        if (tab == 3) {
            // داخل تب پیامک: همان صفحه عوض می‌شود (بدون پنجره‌ی جدا، تا خطای توکن پنجره پیش نیاید)
            TextView back = Ui.pill(this, "← فهرست پیامک‌ها", t.surface, t.text);
            back.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showTab(3);
                }
            });
            LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(WRAP, WRAP);
            bp2.setMargins(0, 0, 0, dp(6));
            box.addView(back, 0, bp2);
            sv.addView(box);
            content.removeAllViews();
            content.addView(sv, new FrameLayout.LayoutParams(MATCH, MATCH));
            return;
        }
        sv.addView(box);
        smsDialog = new AlertDialog.Builder(this)
                .setTitle(sender)
                .setView(sv)
                .setNeutralButton("فهرست", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        showSmsInbox();
                    }
                })
                .setPositiveButton("بستن", null)
                .create();
        smsDialog.show();
    }

    /** پیامک‌ها و تماس‌های بی‌پاسخ را «خوانده‌شده» می‌کند تا آیکون بالای صفحه پاک شود */
    private void markCallsRead() {
        MissedCallListener.clearNow();
        if (!has(Manifest.permission.READ_CALL_LOG)) return;
        if (!has(Manifest.permission.WRITE_CALL_LOG)) {
            requestPermissions(new String[]{Manifest.permission.WRITE_CALL_LOG}, 82);
            return;
        }
        try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(CallLog.Calls.IS_READ, 1);
            getContentResolver().update(CallLog.Calls.CONTENT_URI, v,
                    CallLog.Calls.IS_READ + " = 0", null);
        } catch (Exception ignored) {
        }
    }

    private interface Pick {
        void on(int index);
    }

    private Pick savePref(final String key) {
        return new Pick() {
            @Override
            public void on(int i) {
                kpPrefs().edit().putInt(key, i).apply();
            }
        };
    }

    private LinearLayout chipRow(String[] labels, int sel, final Pick pick) {
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean on = sel == i;
            TextView chip = Ui.pill(this, labels[i],
                    on ? t.primary : Ui.alpha(t.surface, 0xCC), on ? t.onPrimary : t.text);
            chip.setPadding(dp(4), dp(10), dp(4), dp(10));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pick.on(idx);
                    recreate();
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            cp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(chip, cp);
        }
        return row;
    }

    /** باز کردن تنظیمات؛ اگر خطا بدهد، برنامه بسته نمی‌شود و متن خطا با محل آن نشان داده می‌شود */
    private View safeSettings() {
        try {
            return buildSettings();
        } catch (Throwable e) {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(16), dp(16), dp(16), dp(16));
            StringBuilder sb = new StringBuilder("خطا در باز کردن تنظیمات:\n");
            sb.append(e.getClass().getName()).append("\n").append(e.getMessage()).append("\n");
            StackTraceElement[] st = e.getStackTrace();
            for (int i = 0; i < st.length && i < 6; i++) {
                sb.append(st[i].toString()).append("\n");
            }
            box.addView(Ui.text(this, sb.toString(), 13, t.text));
            ScrollView sv = new ScrollView(this);
            sv.addView(box);
            return sv;
        }
    }

    private View buildSettings() {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(24));

        boolean nlOn = isNotifListenerEnabled();
        TextView nlBtn = Ui.pill(this,
                nlOn ? "پاک کردن خودکار علامت تماس از دست رفته: فعال ✓"
                        : "فعال‌سازی پاک شدن خودکار علامت تماس از دست رفته",
                nlOn ? t.surface : t.primary, nlOn ? t.text : t.onPrimary);
        nlBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(MainActivity.this, "تنظیمات اعلان‌ها پیدا نشد", Toast.LENGTH_SHORT).show();
                }
            }
        });
        box.addView(nlBtn, fullTop(8));

        final String[] titles = {"📞  شماره‌گیر پیش‌فرض", "🖼  تصویر پس‌زمینه", "🎨  رنگ‌های شخصی", "🔤  اندازه متن", "⏱  مدت مسدودی تماس‌گیرنده", "🔔  آهنگ زنگ تماس ورودی", "⚡  شماره‌گیری سریع", "💬  پیامک‌ها", "🚫  شماره‌های مسدود", "⌨  صفحه شماره‌گیر"};
        final LinearLayout[] bodies = new LinearLayout[titles.length];
        for (int i = 0; i < titles.length; i++) {
            final int idx = i;
            if (titles[i].contains("پیامک")) {
                // بخش پیامک در تنظیمات نیست؛ از دکمه‌ی «پیامک‌ها» در تب تماس‌ها باز می‌شود
                bodies[i] = new LinearLayout(this);
                continue;
            }
            final LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(4), dp(6), dp(4), dp(10));
            body.setVisibility(View.GONE);
            bodies[i] = body;
            try {
                fillSection(i, body);
            } catch (Exception e) {
                // اگر یک بخش خطا داد، کل تنظیمات باز می‌ماند و متن خطا داخل همان بخش نشان داده می‌شود
                body.addView(Ui.text(MainActivity.this,
                        "خطا در این بخش: " + e.getClass().getSimpleName() + " - " + e.getMessage(),
                        13, t.text2));
            }

            TextView tile = Ui.text(this, titles[i], 16, t.text);
            tile.setPadding(dp(14), dp(12), dp(14), dp(12));
            tile.setBackground(Ui.rect(this, Ui.alpha(t.surface, 0xCC), 14));
            tile.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean wasOpen = bodies[idx].getVisibility() == View.VISIBLE;
                    for (LinearLayout b : bodies) b.setVisibility(View.GONE);
                    if (!wasOpen) bodies[idx].setVisibility(View.VISIBLE);
                }
            });
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(MATCH, WRAP);
            tp.topMargin = dp(8);
            box.addView(tile, tp);
            box.addView(body, new LinearLayout.LayoutParams(MATCH, WRAP));
        }

        TextView tip = Ui.text(this,
                "برای برگشتن به شماره‌گیر قبلی: تنظیمات اندروید ← برنامه‌ها ← برنامه‌های پیش‌فرض ← تلفن.",
                13, t.text2);
        tip.setPadding(0, dp(24), 0, 0);
        box.addView(tip);

        sv.addView(box, new ScrollView.LayoutParams(MATCH, WRAP));
        return sv;
    }

    /** محتوای هر بخش تنظیمات، داخل آکاردئون همان بخش */
    private void fillSection(int index, LinearLayout body) {
        switch (index) {
            case 0: sec0(body); break;
            case 1: sec1(body); break;
            case 2: sec2(body); break;
            case 3: sec3(body); break;
            case 4: sec4(body); break;
            case 5: sec5(body); break;
            case 6: sec6(body); break;
            case 7: sec7(body); break;
            case 8: sec8(body); break;
            case 9: sec9(body); break;
        default:
            break;
        }
    }

    private void sec0(LinearLayout box) {
        boolean def = isDefaultDialer();
        TextView st = Ui.text(this, def
                ? "این برنامه شماره‌گیر پیش‌فرض است ✓ صفحه تماس ورودی و خروجی با تم شما نمایش داده می‌شود."
                : "برای اینکه صفحه تماس ورودی و خروجی هم تم شما را داشته باشد، این برنامه باید شماره‌گیر پیش‌فرض باشد.",
                14, t.text2);
        box.addView(st);
        if (!def) {
            TextView b = Ui.pill(this, "تنظیم به‌عنوان شماره‌گیر پیش‌فرض", t.primary, t.onPrimary);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    requestDefaultDialer();
                }
            });
            box.addView(b, fullTop(10));
        }

        boolean missingPerm = false;
        for (String p : PERMS) if (!has(p)) missingPerm = true;
        if (missingPerm) {
            TextView b = Ui.pill(this, "درخواست اجازه‌های لازم", t.surface, t.text);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    requestMissingPermissions();
                }
            });
            box.addView(b, fullTop(10));
        }

        // background picture
    }
    private void sec1(LinearLayout box) {
        box.addView(Ui.text(this,
                "یک عکس از گالری انتخاب کنید تا پشت همه صفحه‌ها (از جمله صفحه تماس) قرار بگیرد. "
                        + "بدون عکس، طرح نئونی یا گرادیان خود تم نمایش داده می‌شود.",
                14, t.text2));
        TextView pick = Ui.pill(this, "انتخاب تصویر از گالری", t.primary, t.onPrimary);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.setType("image/*");
                    startActivityForResult(i, 3);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "برنامه گالری پیدا نشد", Toast.LENGTH_SHORT).show();
                }
            }
        });
        box.addView(pick, fullTop(10));
        if (Wallpaper.exists(this)) {
            TextView del = Ui.pill(this, "حذف تصویر پس‌زمینه", t.surface, t.text);
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Wallpaper.delete(MainActivity.this);
                    recreate();
                }
            });
            box.addView(del, fullTop(8));
        }

        // custom colors (ready-made themes removed)
    }
    private void sec2(LinearLayout box) {
        box.addView(Ui.text(this, "تم‌های آماده", 14, t.text2));
        String[] names = new String[AppTheme.ALL.length];
        for (int i = 0; i < names.length; i++) names[i] = AppTheme.ALL[i].name;
        box.addView(chipRow(names, AppTheme.index(this), new Pick() {
            @Override
            public void on(int idx) {
                AppTheme.setCurrent(MainActivity.this, idx);
            }
        }), fullTop(4));
        box.addView(Ui.text(this, "پس‌زمینه", 14, t.text2));
        box.addView(swatchGrid(0, t.bg), fullTop(4));
        box.addView(Ui.text(this, "رنگ اصلی", 14, t.text2));
        box.addView(swatchGrid(1, t.primary), fullTop(4));
        box.addView(Ui.text(this, "رنگ تأکید", 14, t.text2));
        box.addView(swatchGrid(2, t.accent), fullTop(4));
        box.addView(Ui.text(this, "رنگ متن", 14, t.text2));
        box.addView(swatchGrid(3, t.text), fullTop(4));
        TextView reset = Ui.pill(this, "بازگردانی رنگ‌های پیش‌فرض", t.surface, t.text);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AppTheme.resetCustom(MainActivity.this);
                recreate();
            }
        });
        box.addView(reset, fullTop(8));

        // text size
    }
    private void sec3(LinearLayout box) {
        LinearLayout sizes = new LinearLayout(this);
        String[] labels = {"کوچک", "متوسط", "بزرگ", "خیلی بزرگ"};
        int curSize = AppTheme.sizeIndex(this);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean sel = curSize == i;
            TextView chip = Ui.pill(this, labels[i],
                    sel ? t.primary : Ui.alpha(t.surface, 0xCC), sel ? t.onPrimary : t.text);
            chip.setPadding(dp(4), dp(10), dp(4), dp(10));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AppTheme.setSize(MainActivity.this, idx);
                    recreate();
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            cp.setMargins(dp(3), 0, dp(3), 0);
            sizes.addView(chip, cp);
        }
        box.addView(sizes, new LinearLayout.LayoutParams(MATCH, WRAP));

        // block duration
    }
    private void sec4(LinearLayout box) {
        box.addView(Ui.text(this,
                "بعد از این مدت، شماره از لیست مسدودها خارج می‌شود و تماس‌هایش دوباره زنگ می‌زنند.",
                14, t.text2));
        final int[] minutesValues = {5, 15, 60, 1440};
        int curMin = InCallActivity.TimedBlock.durationMinutes(this);
        int selMin = 0;
        for (int i = 0; i < minutesValues.length; i++) if (minutesValues[i] == curMin) selMin = i;
        box.addView(chipRow(new String[]{"۵ دقیقه", "۱۵ دقیقه", "۱ ساعت", "۲۴ ساعت"}, selMin,
                new Pick() {
                    @Override
                    public void on(int i) {
                        InCallActivity.TimedBlock.setDurationMinutes(MainActivity.this, minutesValues[i]);
                    }
                }), fullTop(8));

        // incoming ringtone
    }
    private void sec5(LinearLayout box) {
        final String ringUri = getSharedPreferences("ringer", MODE_PRIVATE).getString("uri", null);
        String ringName = "پیش‌فرض گوشی";
        if (ringUri != null) {
            try {
                ringName = RingtoneManager.getRingtone(this, Uri.parse(ringUri)).getTitle(this);
            } catch (Exception e) {
                ringName = "آهنگ انتخابی";
            }
        }
        box.addView(Ui.text(this, "آهنگ فعلی: " + ringName, 14, t.text2));
        TextView pickRing = Ui.pill(this, "انتخاب آهنگ", t.primary, t.onPrimary);
        pickRing.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchRingtonePicker(ringUri);
            }
        });
        box.addView(pickRing, fullTop(6));

        // speed dial note
    }
    private void sec6(LinearLayout box) {
        box.addView(Ui.text(this,
                "افزودن و حذف شماره‌های سریع (۱ تا ۱۰۰) در صفحه‌ی شماره‌گیر انجام می‌شود.",
                14, t.text2));

        // SMS inbox + blocking
    }
    private void sec7(LinearLayout box) {
        box.addView(Ui.text(this,
                "پیامک‌های ورودی را اینجا می‌بینید و می‌توانید فرستنده‌ها را مسدود کنید.",
                14, t.text2));
        TextView smsBtn = Ui.pill(this, "نمایش پیامک‌ها", t.primary, t.onPrimary);
        smsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSmsInbox();
            }
        });
        box.addView(smsBtn, fullTop(6));

        // blocked numbers: list + unblock
    }
    private void sec8(LinearLayout box) {
        final java.util.List<String> blocked = activeBlocked();
        if (blocked.isEmpty()) {
            box.addView(Ui.text(this, "در حال حاضر هیچ شماره‌ای مسدود نیست.", 14, t.text2));
        }
        for (final String num : blocked) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(Ui.rect(this, Ui.alpha(t.surface, 0xCC), 14));
            long leftMs = expiryOfBlock(num) - System.currentTimeMillis();
            long leftMin = Math.max(1, (leftMs + 59999L) / 60000L);
            TextView info = Ui.text(this, num + "  (" + leftMin + " دقیقه مانده)", 15, t.text);
            row.addView(info, new LinearLayout.LayoutParams(0, WRAP, 1f));
            TextView un = Ui.pill(this, "رفع مسدودی", t.primary, t.onPrimary);
            un.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    unblockNumber(num);
                    recreate();
                }
            });
            row.addView(un);
            box.addView(row, fullTop(8));
        }
        if (blocked.size() > 1) {
            TextView all = Ui.pill(this, "رفع مسدودی همه", t.surface, t.text);
            all.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    unblockAllNumbers();
                    recreate();
                }
            });
            box.addView(all, fullTop(8));
        }

        // keypad appearance
    }
    private void sec9(LinearLayout box) {
        box.addView(Ui.text(this, "شکل کلیدها", 14, t.text2));
        box.addView(chipRow(new String[]{"سه‌بعدی دایره", "تخت دایره", "مربع گرد", "قرصی"},
                kpPrefs().getInt("style", 0), savePref("style")), fullTop(6));
        box.addView(Ui.text(this, "اندازه کلید", 14, t.text2));
        box.addView(chipRow(new String[]{"کوچک", "متوسط", "بزرگ"},
                kpPrefs().getInt("size", 1), savePref("size")), fullTop(6));
        box.addView(Ui.text(this, "پس‌زمینه کلید", 14, t.text2));
        box.addView(chipRow(new String[]{"تیره", "روشن", "رنگ تم", "سطح تم"},
                kpPrefs().getInt("bg", 0), savePref("bg")), fullTop(6));
        box.addView(Ui.text(this, "رنگ‌بندی", 14, t.text2));
        box.addView(chipRow(new String[]{"رنگی", "تک‌رنگ (رنگ تم)"},
                kpPrefs().getInt("color", 0), savePref("color")), fullTop(6));
        box.addView(Ui.text(this, "پالت رنگ", 14, t.text2));
        box.addView(chipRow(new String[]{"پیش‌فرض", "رنگین‌کمان", "پاستلی", "هم‌خانواده تم"},
                kpPrefs().getInt("palette", 0), savePref("palette")), fullTop(6));
        box.addView(Ui.text(this, "صدای کلیدها", 14, t.text2));
        box.addView(chipRow(new String[]{"DTMF", "بیپ", "تأیید", "پیپ", "بی‌صدا"},
                kpPrefs().getInt("sound", 0), savePref("sound")), fullTop(6));
        String keyUri = kpPrefs().getString("keysound", null);
        String keyName = "پیش‌فرض (از حالت بالا)";
        if (keyUri != null) {
            try {
                keyName = RingtoneManager.getRingtone(this, Uri.parse(keyUri)).getTitle(this);
            } catch (Exception e) {
                keyName = "صدای انتخابی";
            }
        }
        box.addView(Ui.text(this, "صدای انتخابی از گوشی: " + keyName, 14, t.text2));
        TextView pickKey = Ui.pill(this, "انتخاب صدا از صداهای گوشی", t.primary, t.onPrimary);
        pickKey.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchKeySoundPicker();
            }
        });
        box.addView(pickKey, fullTop(6));

    }

}
