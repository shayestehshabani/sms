package com.example.smsfilter;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.Telephony;
import android.view.View;
import android.widget.*;

import java.util.*;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    // کلمات تبلیغاتی - هر چی خواستی اضافه کن
    static final String[] PROMO_KEYWORDS = {
        "تخفیف", "حراج", "شگفت", "بشتابید", "فرصت محدود", "فروش ویژه",
        "خرید", "جایزه", "قرعه", "کد تخفیف", "لغو 11", "لغو۱۱", "رایگان"
    };

    // شماره‌هایی که همیشه مهم حساب بشن (۱۰ رقم آخر، مثلا "9123456789")
    static final Set<String> WHITELIST = new HashSet<>(Arrays.asList(
        // "9123456789"
    ));

    static final Pattern MOBILE = Pattern.compile("^(0098|98|0)?9\\d{9}$");
    static final Pattern LINK = Pattern.compile(
        "(https?://|www\\.|\\b[a-z0-9-]+\\.(ir|com|net|me)/)", Pattern.CASE_INSENSITIVE);

    List<String> important = new ArrayList<>();
    List<String> promo = new ArrayList<>();
    List<String> other = new ArrayList<>();
    ListView list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout tabs = new LinearLayout(this);
        list = new ListView(this);

        tabs.addView(tabButton("مهم", important));
        tabs.addView(tabButton("تبلیغاتی", promo));
        tabs.addView(tabButton("سایر", other));
        root.addView(tabs);
        root.addView(list);
        setContentView(root);

        String[] perms = {Manifest.permission.READ_SMS, Manifest.permission.READ_CONTACTS};
        if (checkSelfPermission(perms[0]) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(perms[1]) == PackageManager.PERMISSION_GRANTED) {
            load();
        } else {
            requestPermissions(perms, 1);
        }
    }

    Button tabButton(String title, final List<String> data) {
        Button btn = new Button(this);
        btn.setText(title);
        btn.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { show(data); }
        });
        return btn;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        boolean ok = r.length > 0;
        for (int x : r) if (x != PackageManager.PERMISSION_GRANTED) ok = false;
        if (ok) load();
        else Toast.makeText(this, "برای کار برنامه، دسترسی‌ها لازم است", Toast.LENGTH_LONG).show();
    }

    // تبدیل ارقام فارسی و عربی به انگلیسی
    String normalize(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch >= '۰' && ch <= '۹') sb.append((char) ('0' + (ch - '۰')));
            else if (ch >= '٠' && ch <= '٩') sb.append((char) ('0' + (ch - '٠')));
            else sb.append(ch);
        }
        return sb.toString();
    }

    String last10(String s) {
        String d = normalize(s).replaceAll("[^0-9]", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    boolean isMobile(String s) {
        String d = normalize(s).replace("+", "").replace(" ", "").replace("-", "");
        return MOBILE.matcher(d).matches();
    }

    Set<String> loadContacts() {
        Set<String> set = new HashSet<>();
        Cursor c = getContentResolver().query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null);
        if (c != null) {
            while (c.moveToNext()) {
                String n = c.getString(0);
                if (n != null) set.add(last10(n));
            }
            c.close();
        }
        return set;
    }

    boolean looksPromo(String body) {
        String t = normalize(body);
        for (String k : PROMO_KEYWORDS) if (t.contains(k)) return true;
        return LINK.matcher(t).find() && t.contains("خرید");
    }

    void load() {
        Set<String> contacts = loadContacts();
        Cursor c = getContentResolver().query(
            Telephony.Sms.Inbox.CONTENT_URI,
            new String[]{Telephony.Sms.ADDRESS, Telephony.Sms.BODY},
            null, null, "date DESC");
        if (c != null) {
            while (c.moveToNext()) {
                String sender = c.getString(0);
                if (sender == null) continue;
                String body = c.getString(1) == null ? "" : c.getString(1);
                String item = sender + "\n" + body;
                String key = last10(sender);
                if (contacts.contains(key) || WHITELIST.contains(key) || isMobile(sender)) important.add(item);
                else if (looksPromo(body)) promo.add(item);
                else other.add(item);
            }
            c.close();
        }
        show(important);
    }

    void show(List<String> items) {
        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, items));
    }
}
