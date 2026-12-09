package com.suishouji.ledger;

import android.app.Notification;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * 只做一件事：盯微信 / 支付宝的通知，把支付类通知放进待入账队列。
 * 没有联网代码，也不申请 INTERNET 权限。
 * 连上后每分钟写一次心跳，App 里能看出它到底活没活。
 */
public class PayListener extends NotificationListenerService {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable beatTask = new Runnable() {
        @Override
        public void run() {
            PendingStore.beat(PayListener.this);
            handler.postDelayed(this, 60000);
        }
    };

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        PendingStore.beat(this);
        PendingStore.log(this, "[已连接] 通知监听已生效");
        handler.removeCallbacks(beatTask);
        handler.post(beatTask);
    }

    @Override
    public void onListenerDisconnected() {
        handler.removeCallbacks(beatTask);
        PendingStore.log(this, "[断开] 监听被系统断开，回 App 里点「重新连接」");
        super.onListenerDisconnected();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null || sbn.getNotification() == null) return;
            String pkg = sbn.getPackageName();
            if (!"com.tencent.mm".equals(pkg) && !"com.eg.android.AlipayGphone".equals(pkg)) return;

            PendingStore.beat(this);

            Bundle ex = sbn.getNotification().extras;
            if (ex == null) return;

            StringBuilder sb = new StringBuilder();
            add(sb, ex.getCharSequence(Notification.EXTRA_TITLE));
            add(sb, ex.getCharSequence(Notification.EXTRA_TEXT));
            add(sb, ex.getCharSequence(Notification.EXTRA_BIG_TEXT));
            add(sb, ex.getCharSequence(Notification.EXTRA_SUB_TEXT));
            String all = sb.toString();
            if (all.length() == 0) return;

            Tx tx = PayParser.parse(pkg, all, sbn.getPostTime());
            if (tx != null) {
                PendingStore.append(this, tx);
                PendingStore.log(this, "[入账] " + all);
            } else if (looksLikePay(all)) {
                PendingStore.log(this, "[未识别] " + all);
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean looksLikePay(String s) {
        return s.contains("支付") || s.contains("收款") || s.contains("付款")
                || s.contains("¥") || s.contains("￥") || s.contains("元");
    }

    private static void add(StringBuilder sb, CharSequence cs) {
        if (cs == null) return;
        String s = cs.toString().trim();
        if (s.length() == 0) return;
        if (sb.length() > 0) sb.append(" | ");
        sb.append(s);
    }
}
