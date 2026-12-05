package com.example.dialertheme;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.telephony.SmsManager;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** نوشتن و ارسال پیامک، با رنگ‌بندی تم برنامه و انتخاب مخاطب */
public class SmsSendActivity extends Activity {

    private AppTheme t;
    private EditText toField, bodyField;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        t = AppTheme.current(this);
        Ui.styleWindow(this, t);
        if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.SEND_SMS,
                    Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS}, 84);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));

        TextView title = Ui.text(this, "پیامک جدید", 20, t.primary);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title, fullWidth(0));

        toField = field("شماره گیرنده", InputType.TYPE_CLASS_PHONE, false);
        root.addView(toField, fullWidth(12));

        TextView pick = Ui.pill(this, "انتخاب از مخاطبین", t.surface, t.text);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickContact();
            }
        });
        root.addView(pick, wrapAt(8));

        bodyField = field("متن پیامک", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, true);
        bodyField.setGravity(Gravity.TOP | Gravity.START);
        bodyField.setMinLines(4);
        root.addView(bodyField, fullWidth(12));

        TextView send = Ui.pill(this, "ارسال", t.primary, t.onPrimary);
        send.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                send();
            }
        });
        root.addView(send, wrapAt(12));

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);

        String number = getIntent().getStringExtra("number");
        if (number == null && getIntent().getData() != null) {
            number = getIntent().getData().getSchemeSpecificPart();
        }
        if (number != null) toField.setText(number);
        String body = getIntent().getStringExtra("sms_body");
        if (body != null) bodyField.setText(body);
    }

    private EditText field(String hint, int type, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextColor(t.text);
        e.setHintTextColor(t.text2);
        e.setBackground(Ui.rect(this, Ui.alpha(t.surface, 0xCC), 12));
        e.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        if (!multi) e.setSingleLine(true);
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        return e;
    }

    private LinearLayout.LayoutParams fullWidth(int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(this, topDp);
        return p;
    }

    private LinearLayout.LayoutParams wrapAt(int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(this, topDp);
        return p;
    }

    private void pickContact() {
        Intent i = new Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI);
        i.setType(ContactsContract.Contacts.CONTENT_TYPE);
        try {
            startActivityForResult(i, 85);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "برنامه‌ی مخاطبین پیدا نشد", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int rc, int res, Intent data) {
        super.onActivityResult(rc, res, data);
        if (rc == 85 && res == RESULT_OK && data != null && data.getData() != null) {
            loadNumbers(data.getData());
        }
    }

    private void loadNumbers(Uri contactUri) {
        String contactId = null;
        Cursor cur = null;
        try {
            cur = getContentResolver().query(contactUri,
                    new String[]{ContactsContract.Contacts._ID}, null, null, null);
            if (cur != null && cur.moveToFirst()) contactId = cur.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        if (contactId == null) {
            Toast.makeText(this, "مخاطب خوانده نشد", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<String> numbers = new ArrayList<>();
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
        if (numbers.size() == 1) {
            toField.setText(numbers.get(0));
            return;
        }
        final String[] items = numbers.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("کدام شماره؟")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        toField.setText(items[which]);
                    }
                })
                .setNegativeButton("انصراف", null)
                .show();
    }

    private void send() {
        String to = toField.getText().toString().trim();
        String text = bodyField.getText().toString().trim();
        if (to.isEmpty() || text.isEmpty()) {
            Toast.makeText(this, "شماره و متن را وارد کنید", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            SmsManager sms = SmsManager.getDefault();
            ArrayList<String> parts = sms.divideMessage(text);
            sms.sendMultipartTextMessage(to, null, parts, null, null);
            SmsStore.insert(this, to, text, System.currentTimeMillis(), true);
            Toast.makeText(this, "پیامک ارسال شد", Toast.LENGTH_SHORT).show();
            finish();
        } catch (SecurityException e) {
            Toast.makeText(this, "اجازه‌ی ارسال پیامک داده نشده است", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "ارسال انجام نشد: " + e.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
        }
    }
}
