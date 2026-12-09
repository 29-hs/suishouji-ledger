package com.suishouji.ledger;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从通知文字里判断是不是一笔支付，并抠出金额。
 * 只认：包名是微信/支付宝，且文字里带“微信支付”或支付/收款关键词。
 */
public class PayParser {

    private static final Pattern AMT = Pattern.compile(
            "(?:[¥￥]\\s*)((?:\\d{1,3}(?:,\\d{3})+|\\d{1,7})(?:\\.\\d{1,2})?)"
                    + "|((?:\\d{1,3}(?:,\\d{3})+|\\d{1,7})(?:\\.\\d{1,2})?)\\s*元");

    public static Tx parse(String pkg, String text, long postTime) {
        if (text == null) return null;
        String t = text.replace('\n', ' ').replace('\r', ' ').trim();
        if (t.length() == 0) return null;

        boolean wx = "com.tencent.mm".equals(pkg);
        boolean ali = "com.eg.android.AlipayGphone".equals(pkg);
        if (!wx && !ali) return null;

        // 微信：只认“微信支付”这个服务号发的通知，避免把群聊里聊到“支付”当成交易
        if (wx && t.indexOf("微信支付") < 0 && t.indexOf("支付凭证") < 0) return null;

        boolean income = t.contains("收款") || t.contains("到账") || t.contains("退款") || t.contains("收入");
        boolean outcome = t.contains("支付成功") || t.contains("付款成功") || t.contains("已支付")
                || t.contains("消费") || t.contains("扣款") || t.contains("付款");
        if (!income && !outcome) return null;
        if (t.contains("退款")) { income = true; outcome = false; }

        Matcher m = AMT.matcher(t);
        if (!m.find()) return null;
        String g = m.group(1) != null ? m.group(1) : m.group(2);
        if (g == null) return null;
        double amt;
        try {
            amt = Double.parseDouble(g.replace(",", ""));
        } catch (Exception e) {
            return null;
        }
        if (amt <= 0 || amt >= 100000) return null;

        Tx tx = new Tx();
        tx.amount = Math.round(amt * 100) / 100.0;
        tx.ts = postTime > 0 ? postTime : System.currentTimeMillis();
        tx.type = (income && !outcome) ? "income" : "expense";
        tx.src = pkg;
        tx.note = t.length() > 40 ? t.substring(0, 40) : t;
        tx.id = pkg + ":" + tx.ts + ":" + tx.amount;
        return tx;
    }
}
