package com.feather.earphone.core;

import android.media.AudioDeviceInfo;

import java.util.Set;

/** 연결된 출력 기기 중 소리를 보낼 이어폰을 고름. 앱과 권한 서버가 함께 씀. */
public final class DevicePicker {
    /** 유선 먼저, 없으면 블루투스. */
    public static final int MODE_AUTO = 0;
    public static final int MODE_WIRED_ONLY = 1;
    public static final int MODE_BT_ONLY = 2;
    /** CI 에뮬레이터 테스트 전용: 폰 스피커로 보냄. */
    public static final int MODE_SPEAKER_TEST = 9;

    private DevicePicker() {}

    public static boolean isWired(int type) {
        return type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                || type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                || type == AudioDeviceInfo.TYPE_USB_HEADSET
                || type == AudioDeviceInfo.TYPE_USB_DEVICE;
    }

    public static boolean isBluetooth(int type) {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || type == 26 /* TYPE_BLE_HEADSET (API 31) */;
    }

    public static String key(AudioDeviceInfo d) {
        return d.getType() + "|" + d.getAddress();
    }

    public static AudioDeviceInfo pick(AudioDeviceInfo[] outputs, int mode, Set<String> excludedBt) {
        if (outputs == null) return null;
        if (mode == MODE_SPEAKER_TEST) {
            for (AudioDeviceInfo d : outputs) {
                if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) return d;
            }
            return null;
        }
        AudioDeviceInfo wired = null;
        AudioDeviceInfo bt = null;
        for (AudioDeviceInfo d : outputs) {
            if (!d.isSink()) continue;
            int t = d.getType();
            if (wired == null && isWired(t)) {
                wired = d;
            } else if (bt == null && isBluetooth(t)
                    && (excludedBt == null || !excludedBt.contains(d.getAddress()))) {
                bt = d;
            }
        }
        switch (mode) {
            case MODE_WIRED_ONLY:
                return wired;
            case MODE_BT_ONLY:
                return bt;
            default:
                return wired != null ? wired : bt;
        }
    }

    /** 화면·알림에 보여 줄 기기 이름. */
    public static String label(AudioDeviceInfo d) {
        if (d == null) return "없음";
        int t = d.getType();
        if (isWired(t)) return "유선 이어폰";
        if (isBluetooth(t)) {
            CharSequence name = d.getProductName();
            return name != null && name.length() > 0 ? "블루투스 · " + name : "블루투스 이어폰";
        }
        if (t == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) return "폰 스피커(테스트)";
        return "기기 " + t;
    }
}
