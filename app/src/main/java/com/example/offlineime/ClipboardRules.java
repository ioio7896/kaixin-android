package com.example.offlineime;

import java.util.regex.Pattern;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;

final class ClipboardRules {
    static boolean canCapture(long stamp,boolean event,long last,long after) {
        if (stamp<=0) return event || after==0;
        return stamp>last && stamp>after;
    }

    private static final Pattern SECRET = Pattern.compile(
            "(?i)(?:验证码|动态码|校验码|一次性密码|\\botp\\b|one[- ]?time code|verification code|安全码|密码|pass(?:word|code))[^\\r\\n]{0,16}[a-z0-9]{4,}"
            +"|[0-9]{4,8}\\s*(?:是您的验证码|is your (?:verification )?code)"
            +"|[?&#](?:access_token|token|api_key|secret|password|auth|session|refresh_token)=[^\\s&]+"
            +"|https?://[^\\s/:]+:[^\\s/@]+@|(?<!\\d)\\d{6}(?:19|20)\\d{9}[\\dx](?!\\d)");
    private static final Pattern CARD = Pattern.compile("(?<!\\d)(?:[0-9][ -]?){12,18}[0-9](?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?:\\+?86[- ]?)?1[3-9]\\d{9}|0\\d{2,3}[- ]?\\d{7,8}");
    private static final Pattern LINK = Pattern.compile("(?i)^(?:https?://|www\\.)\\S+");
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final Pattern ADDRESS = Pattern.compile("(?:省|市|区|县|镇|街道|路).{1,60}(?:街|路|巷|号|栋|室|村|小区)");
    static boolean sensitive(String value,boolean phones) {
        if (SECRET.matcher(value).find() || phones && PHONE.matcher(value).find()) return true;
        java.util.regex.Matcher m=CARD.matcher(value);
        while (m.find()) {
            String digits=m.group().replace(" ","").replace("-","");
            int sum=0;
            boolean twice=false;
            for (int i=digits.length()-1;i>=0;i--) {
                int d=digits.charAt(i)-48;
                if (twice) d*=2;
                sum+=d>9?d-9:d;
                twice=!twice;
            }
            if (sum%10==0) return true;
        }
        return false;
    }
    static boolean hasPhone(String value) { return PHONE.matcher(value).find(); }
    static String category(String value) {
        String s=value.trim();
        if (LINK.matcher(s).matches()) return "链接";
        if (PHONE.matcher(s).matches()) return "电话";
        if (EMAIL.matcher(s).matches()) return "邮箱";
        if (s.matches("[0-9]+")) return "数字";
        if (ADDRESS.matcher(s).find()) return "地址";
        return "文本";
    }
    static List<ClipboardHistoryStore.Entry> filter(List<ClipboardHistoryStore.Entry> rows,String filter,String query,boolean protect,boolean phone) {
        List<ClipboardHistoryStore.Entry> result=new ArrayList<>();
        String q=query.trim().toLowerCase(Locale.ROOT);
        for (ClipboardHistoryStore.Entry e:rows) {
            if (protect && e.sensitive(phone)) continue;
            if (!q.isEmpty() && !e.text.toLowerCase(Locale.ROOT).contains(q)) continue;
            switch (filter) {
                case "all": break;
                case "recent": if (e.pinned) continue; break;
                case "pinned": if (!e.pinned) continue; break;
                case "长文本": if (e.text.length()<200) continue; break;
                default: if (!e.category().equals(filter)) continue;
            }
            result.add(e);
        }
        return result;
    }
}
