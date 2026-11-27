package com.feather.earphone.core;

import android.util.Log;

/** 공통 로그. CI 테스트가 이 태그로 결과를 읽음. */
public final class L {
    public static final String TAG = "EarphoneRouter";

    private L() {}

    public static void i(String msg) {
        Log.i(TAG, msg);
    }

    public static void w(String msg, Throwable t) {
        Log.w(TAG, msg, t);
    }
}
