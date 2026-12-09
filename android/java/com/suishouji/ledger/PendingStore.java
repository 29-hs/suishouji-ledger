package com.suishouji.ledger;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 待入账队列 + 调试日志，都存在本机 SharedPreferences 里，不联网。
 */
public class PendingStore {

    private static final String PREF = "suishouji_auto";
    private static final String KEY_PENDING = "pending";
    private static final String KEY_LOG = "log";
    private static final int MAX_PENDING = 500;
    private static final int MAX_LOG = 40;

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 追加一笔；同金额 90 秒内视为重复（微信会连发多条通知） */
    public static synchronized void append(Context c, Tx t) {
        try {
            SharedPreferences p = sp(c);
            JSONArray arr = new JSONArray(p.getString(KEY_PENDING, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (Math.abs(o.optDouble("amount", 0) - t.amount) < 0.005
                        && Math.abs(o.optLong("ts", 0) - t.ts) < 90000) {
                    return;
                }
            }
            arr.put(t.toJson());
            while (arr.length() > MAX_PENDING) arr.remove(0);
            p.edit().putString(KEY_PENDING, arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    public static synchronized String peek(Context c) {
        return sp(c).getString(KEY_PENDING, "[]");
    }

    public static synchronized void clear(Context c) {
        sp(c).edit().putString(KEY_PENDING, "[]").apply();
    }

    /** 记录最近看到的通知原文，方便排查“为什么没抓到” */
    public static synchronized void log(Context c, String raw) {
        try {
            SharedPreferences p = sp(c);
            JSONArray arr = new JSONArray(p.getString(KEY_LOG, "[]"));
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            String s = raw == null ? "" : raw;
            if (s.length() > 200) s = s.substring(0, 200);
            o.put("raw", s);
            arr.put(o);
            while (arr.length() > MAX_LOG) arr.remove(0);
            p.edit().putString(KEY_LOG, arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    public static synchronized String logJson(Context c) {
        return sp(c).getString(KEY_LOG, "[]");
    }

    private static final String KEY_BEAT = "beat";

    /** 监听服务还活着的证据：连上后每分钟写一次 */
    public static synchronized void beat(Context c) {
        try {
            sp(c).edit().putLong(KEY_BEAT, System.currentTimeMillis()).apply();
        } catch (Throwable ignored) {
        }
    }

    public static synchronized long lastBeat(Context c) {
        try {
            return sp(c).getLong(KEY_BEAT, 0);
        } catch (Throwable e) {
            return 0;
        }
    }
}
