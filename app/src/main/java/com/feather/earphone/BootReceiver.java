package com.feather.earphone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.feather.earphone.core.Prefs;

/** 재부팅·앱 업데이트 뒤 자동 시작 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Prefs p = new Prefs(context);
        if (p.enabled() && p.startOnBoot()) {
            RouterService.refresh(context);
        }
    }
}
