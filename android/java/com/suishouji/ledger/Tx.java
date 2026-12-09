package com.suishouji.ledger;

import org.json.JSONObject;

/** 一笔自动抓到的交易 */
public class Tx {
    public String id;
    public long ts;
    public double amount;
    public String type;   // expense | income
    public String note;   // 通知原文摘要
    public String src;    // 来源包名

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id == null ? "" : id);
            o.put("ts", ts);
            o.put("amount", amount);
            o.put("type", type);
            o.put("note", note == null ? "" : note);
            o.put("src", src == null ? "" : src);
        } catch (Exception ignored) {
        }
        return o;
    }
}
