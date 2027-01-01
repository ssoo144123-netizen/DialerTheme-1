package com.example.dialertheme;

import android.content.Context;
import android.database.Cursor;
import android.provider.ContactsContract;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;

/** دفتر مخاطبین خود برنامه: ذخیره‌ی مستقل در حافظه‌ی برنامه (نه وابسته به مخاطبین گوشی) */
public final class AppContacts {

    public static class Entry {
        public long id;
        public String name = "";
        public List<String> numbers = new ArrayList<>();
    }

    private AppContacts() {
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), "contacts.json");
    }

    public static List<Entry> load(Context c) {
        List<Entry> out = new ArrayList<>();
        File f = file(c);
        if (!f.exists()) return out;
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int read = 0;
            while (read < buf.length) {
                int r = in.read(buf, read, buf.length - read);
                if (r < 0) break;
                read += r;
            }
            in.close();
            JSONArray arr = new JSONArray(new String(buf, 0, read, "UTF-8"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Entry e = new Entry();
                e.id = o.optLong("id");
                e.name = o.optString("name");
                JSONArray nums = o.optJSONArray("numbers");
                if (nums != null) {
                    for (int k = 0; k < nums.length(); k++) e.numbers.add(nums.optString(k));
                }
                out.add(e);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void save(Context c, List<Entry> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Entry e : list) {
                JSONObject o = new JSONObject();
                o.put("id", e.id);
                o.put("name", e.name);
                JSONArray nums = new JSONArray();
                for (String n : e.numbers) nums.put(n);
                o.put("numbers", nums);
                arr.put(o);
            }
            Writer w = new OutputStreamWriter(new FileOutputStream(file(c)), "UTF-8");
            w.write(arr.toString());
            w.close();
        } catch (Exception ignored) {
        }
    }

    /** کلید یکتای شماره: آخرین ۹ رقم */
    public static String key(String number) {
        if (number == null) return null;
        String d = number.replaceAll("[^0-9]", "");
        if (d.isEmpty()) return null;
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    public static Entry newEntry(List<Entry> list) {
        Entry e = new Entry();
        long max = 0;
        for (Entry x : list) max = Math.max(max, x.id);
        e.id = max + 1;
        return e;
    }

    /** وارد کردن مخاطبین گوشی به دفتر برنامه (بدون تکرار)؛ تعداد اضافه‌شده */
    public static int importFromPhone(Context c) {
        List<Entry> list = load(c);
        int added = 0;
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER},
                    null, null, null);
            while (cur != null && cur.moveToNext()) {
                String name = cur.getString(0);
                String number = cur.getString(1);
                String k = key(number);
                if (k == null) continue;
                boolean exists = false;
                for (Entry e : list) {
                    for (String n : e.numbers) {
                        if (k.equals(key(n))) exists = true;
                    }
                }
                if (exists) continue;
                Entry e = newEntry(list);
                e.name = name == null ? "" : name;
                e.numbers.add(number.trim());
                list.add(e);
                added++;
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        save(c, list);
        return added;
    }
}
