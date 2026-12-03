package com.example.dialertheme;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.telephony.SmsManager;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

/** نوشتن و ارسال پیامک (از فهرست پیامک‌ها یا وقتی برنامه از بیرون پیامک را باز می‌کند) */
public class SmsSendActivity extends Activity {

    private EditText toField, bodyField;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (checkSelfPermission(android.Manifest.permission.SEND_SMS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.SEND_SMS,
                    android.Manifest.permission.READ_SMS, android.Manifest.permission.RECEIVE_SMS}, 84);
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        toField = new EditText(this);
        toField.setHint("شماره گیرنده");
        toField.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        bodyField = new EditText(this);
        bodyField.setHint("متن پیامک");
        Button send = new Button(this);
        send.setText("ارسال");

        root.addView(toField);
        root.addView(bodyField);
        root.addView(send);
        setContentView(root);

        // شماره و متن از خود برنامه یا از بیرون (smsto:) می‌آید
        String number = getIntent().getStringExtra("number");
        if (number == null && getIntent().getData() != null) {
            Uri u = getIntent().getData();
            number = u.getSchemeSpecificPart();
        }
        if (number != null) toField.setText(number);
        String body = getIntent().getStringExtra("sms_body");
        if (body != null) bodyField.setText(body);

        send.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                send();
            }
        });
    }

    private void send() {
        String to = toField.getText().toString().trim();
        String text = bodyField.getText().toString().trim();
        if (to.isEmpty() || text.isEmpty()) {
            Toast.makeText(this, "شماره و متن را وارد کنید", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            SmsManager.getDefault().sendTextMessage(to, null, text, null, null);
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
