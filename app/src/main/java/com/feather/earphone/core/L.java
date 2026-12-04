package com.feather.earphone.core;

import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** 공통 로그. CI 테스트가 이 태그로 결과를 읽음. 최근 기록은 메모리에도 남겨 원인 기록에 씀. */
public final class L {
    public static final String TAG = "EarphoneRouter";
    private static final int KEEP = 80;
    private static final ArrayDeque<String> RECENT = new ArrayDeque<>();

    private L() {}

    private static synchronized void keep(String msg) {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date());
        RECENT.addLast(t + " " + msg);
        while (RECENT.size() > KEEP) RECENT.removeFirst();
    }

    /** 최근 기록 (오래된 것부터) */
    public static synchronized String recent() {
        StringBuilder b = new StringBuilder();
        for (String s : RECENT) b.append(s).append('\n');
        return b.toString();
    }

    public static void i(String msg) {
        Log.i(TAG, msg);
        keep(msg);
    }

    public static void w(String msg, Throwable t) {
        Log.w(TAG, msg, t);
        keep(msg + (t == null ? "" : " — " + t));
    }
}
