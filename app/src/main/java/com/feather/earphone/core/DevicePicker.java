package com.feather.earphone.core;

import android.media.AudioDeviceInfo;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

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

    /** 기기 갈래: 같은 이어폰이 블루투스 일반(8)·LE 오디오(26)로 둘 다 잡히는 경우가 있어서 종류 대신 갈래로 비교함 */
    public static int kind(int type) {
        if (isUsb(type)) return 1;
        if (isWired(type)) return 2;
        if (isBluetooth(type)) return 3;
        return 100 + type;
    }

    /** 측정된 출력이 원하는 이어폰과 같은 갈래인지 (블루투스 8 ↔ 26 은 같은 것으로 봄) */
    public static boolean sameKind(int routed, int want) {
        return routed == want || (routed >= 0 && kind(routed) == kind(want));
    }

    /** C타입(USB) 이어폰 */
    public static boolean isUsb(int type) {
        return type == AudioDeviceInfo.TYPE_USB_HEADSET || type == AudioDeviceInfo.TYPE_USB_DEVICE;
    }

    public static boolean isBluetooth(int type) {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || type == 26 /* TYPE_BLE_HEADSET (API 31) */;
    }

    public static String key(AudioDeviceInfo d) {
        return d.getType() + "|" + d.getAddress();
    }

    /**
     * 블루투스 기기를 가리키는 짧은 이름표. 일반 앱에는 주소 앞부분이 가려져서(XX:XX:XX:XX:EE:FF) 보이고
     * 권한 서버에는 전체 주소가 보이므로, 둘 다 같은 값이 나오도록 주소 끝 두 자리(EE:FF)만 씀.
     */
    public static String btId(AudioDeviceInfo d) {
        return tail(d.getAddress(), d.getProductName());
    }

    static String tail(String address, CharSequence name) {
        if (address != null && address.length() >= 5 && address.charAt(address.length() - 3) == ':') {
            return address.substring(address.length() - 5).toUpperCase(Locale.ROOT);
        }
        String n = name == null ? "" : name.toString();
        return "n_" + n.replaceAll("[\\s,|]", "_");
    }

    /** 예전 버전(전체 주소로 저장)과 지금 버전(끝 두 자리) 모두 맞춰 봄 */
    public static boolean isExcluded(AudioDeviceInfo d, Set<String> excluded) {
        if (excluded == null || excluded.isEmpty()) return false;
        String id = btId(d);
        for (String e : excluded) {
            if (e == null) continue;
            String t = e.startsWith("n_") ? e : tail(e, null);
            if (t.equals(id)) return true;
        }
        return false;
    }

    /** 차량 블루투스로 보이는 이름 (처음 보일 때 자동으로 '이어폰 아님'으로 빼 둠) */
    private static final Pattern CAR = Pattern.compile(
            "(?i)(\\bcar\\b|\\bvw\\b|volkswagen|tiguan|\\bmib|\\bhyundai|\\bkia\\b|genesis|"
                    + "\\bbmw\\b|benz|mercedes|\\baudi\\b|toyota|lexus|\\bhonda\\b|\\bford\\b|chevrolet|"
                    + "renault|tesla|volvo|porsche|skoda|\\bseat\\b|cupra|peugeot|jeep|nissan|"
                    + "mazda|subaru|landrover|land rover|jaguar|kgm|ssangyong|my ?car|carkit|car ?kit|"
                    + "현대|기아|제네시스|자동차|차량)");

    public static boolean looksLikeCar(CharSequence name) {
        return name != null && CAR.matcher(name).find();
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
            } else if (bt == null && isBluetooth(t) && !isExcluded(d, excludedBt)) {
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
        if (isUsb(t)) return "C타입 이어폰";
        if (isWired(t)) return "유선 이어폰";
        if (isBluetooth(t)) {
            CharSequence name = d.getProductName();
            return name != null && name.length() > 0 ? "블루투스 · " + name : "블루투스 이어폰";
        }
        if (t == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) return "폰 스피커(테스트)";
        return "기기 " + t;
    }
}
