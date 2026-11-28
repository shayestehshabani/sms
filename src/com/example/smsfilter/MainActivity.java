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

    // کلمات تبلیغاتی قوی: وجود یکی از اینها برای فرستنده غیرموبایل کافیه
    static final String[] PROMO_STRONG = {
        "تخفیف", "حراج", "شگفت", "بشتابید", "فرصت محدود", "فروش ویژه",
        "جایزه", "قرعه", "رایگان", "جشنواره", "پیشنهاد ویژه", "هدیه",
        "ارسال رایگان", "کد تخفیف", "عیدانه", "یلدا", "بلک فرایدی"
    };
    // کلمات ضعیف: فقط همراه لینک یا کلمه قوی حساب می‌شن
    static final String[] PROMO_WEAK = {
        "خرید", "سفارش", "ثبت نام", "ثبت‌نام", "عضویت", "فروشگاه", "کمپین"
    };
    // کلمات پیام‌های بانکی و خدماتی
    static final String[] BANK_WORDS = {
        "رمز", "کد تایید", "کد تأیید", "رمز پویا", "رمز یکبار", "واریز", "برداشت",
        "مانده", "موجودی", "بانک", "حساب", "کارت", "تراکنش", "ریال", "انتقال",
        "پرداخت", "قبض", "otp", "verification", "code"
    };

    // شماره‌هایی که همیشه مهم حساب بشن (۱۰ رقم آخر، مثلا "9123456789")
    static final Set<String> WHITELIST = new HashSet<>(Arrays.asList(
        // "9123456789"
    ));

    static final Pattern MOBILE = Pattern.compile("^(0098|98|0)?9\\d{9}$");
    static final Pattern OPTOUT = Pattern.compile("لغو\\s*11");
    static final Pattern LINK = Pattern.compile(
        "(https?://|www\\.|\\b[a-z0-9-]+\\.(ir|com|net|me|org)\\b)", Pattern.CASE_INSENSITIVE);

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

    // یکسان‌سازی ارقام و حروف عربی/فارسی و حذف نیم‌فاصله
    String normalize(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch >= '۰' && ch <= '۹') sb.append((char) ('0' + (ch - '۰')));
            else if (ch >= '٠' && ch <= '٩') sb.append((char) ('0' + (ch - '٠')));
            else if (ch == 'ي') sb.append('ی');
            else if (ch == 'ك') sb.append('ک');
            else if (ch == '\u200c') sb.append(' ');
            else sb.append(ch);
        }
        return sb.toString().toLowerCase();
    }

    String last10(String s) {
        String d = normalize(s).replaceAll("[^0-9]", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    boolean isMobile(String s) {
        String d = normalize(s).replace("+", "").replace(" ", "").replace("-", "");
        return MOBILE.matcher(d).matches();
    }

    int count(String t, String[] words) {
        int n = 0;
        for (String w : words) if (t.contains(normalize(w))) n++;
        return n;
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

    // 0 = مهم، 1 = تبلیغاتی، 2 = سایر
    int classify(String sender, String body, Set<String> contacts) {
        String key = last10(sender);
        if (contacts.contains(key) || WHITELIST.contains(key)) return 0;

        String t = normalize(body);
        boolean optOut = OPTOUT.matcher(t).find();
        boolean link = LINK.matcher(t).find();
        int strong = count(t, PROMO_STRONG);
        int weak = count(t, PROMO_WEAK);
        int bank = count(t, BANK_WORDS);

        if (isMobile(sender)) {
            // شماره موبایل ذخیره‌نشده: فقط اگر شواهد تبلیغاتی قوی باشه
            if (optOut || strong >= 2 || (link && (strong + weak) >= 1)) return 1;
            return 0;
        }

        // سرشماره یا نام فرستنده (بانک، فروشگاه، ...)
        if (optOut) return 1;
        if (bank >= 1 && strong == 0) return 0;
        if (strong >= 1 || (link && weak >= 1)) return 1;
        if (bank >= 1) return 0;
        return 2;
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
                int cat = classify(sender, body, contacts);
                if (cat == 0) important.add(item);
                else if (cat == 1) promo.add(item);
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
