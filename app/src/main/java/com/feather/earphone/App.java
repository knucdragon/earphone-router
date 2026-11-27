package com.feather.earphone;

import android.app.Application;
import android.content.Context;

import com.feather.earphone.core.L;

import org.lsposed.hiddenapibypass.HiddenApiBypass;

public class App extends Application {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        // 오디오 정책 API는 숨은 시스템 API라서 앱에서 부를 수 있게 풀어 둠
        try {
            HiddenApiBypass.addHiddenApiExemptions("L");
        } catch (Throwable t) {
            L.w("hidden api bypass failed", t);
        }
    }
}
