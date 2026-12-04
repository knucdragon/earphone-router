package com.feather.earphone.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 앱 설정 저장. */
public final class Prefs {
    public static final int WAY_UNKNOWN = 0;
    /** 앱 권한만으로 규칙 등록이 되는 경우 */
    public static final int WAY_DIRECT = 1;
    /** 무선 디버깅으로 띄운 권한 서버를 쓰는 경우 */
    public static final int WAY_HELPER = 2;

    /** 화면에 보여 줄 상태 종류 */
    public static final String STATUS_OK = "ok";
    public static final String STATUS_IDLE = "idle";
    public static final String STATUS_WAIT = "wait";
    public static final String STATUS_WARN = "warn";
    public static final String STATUS_OFF = "off";
    /** 무선 디버깅을 사용자가 켜 줘야 하는 상태 (알림에 바로가기 버튼) */
    public static final String STATUS_DEV_SETTINGS = "dev";

    private final SharedPreferences sp;

    public Prefs(Context context) {
        sp = context.getApplicationContext().getSharedPreferences("earphone", Context.MODE_PRIVATE);
    }

    public boolean enabled() { return sp.getBoolean("enabled", false); }
    public void setEnabled(boolean v) { sp.edit().putBoolean("enabled", v).apply(); }

    public boolean startOnBoot() { return sp.getBoolean("boot", true); }
    public void setStartOnBoot(boolean v) { sp.edit().putBoolean("boot", v).apply(); }

    public int deviceMode() { return sp.getInt("deviceMode", DevicePicker.MODE_AUTO); }
    public void setDeviceMode(int v) { sp.edit().putInt("deviceMode", v).apply(); }

    public int way() { return sp.getInt("way", WAY_UNKNOWN); }
    public void setWay(int v) { sp.edit().putInt("way", v).apply(); }

    /** 이어폰으로 보낼 앱 패키지 (순서 유지) */
    public List<String> targets() {
        String s = sp.getString("targets", null);
        if (s == null) return new ArrayList<>();
        List<String> out = new ArrayList<>();
        for (String p : s.split(",")) if (!p.isEmpty()) out.add(p);
        return out;
    }

    public void setTargets(List<String> pkgs) {
        sp.edit().putString("targets", String.join(",", new LinkedHashSet<>(pkgs))).apply();
    }

    public boolean targetsInitialized() { return sp.contains("targets"); }

    /** 이어폰으로 쓰지 않을 블루투스 기기 주소 */
    public Set<String> excludedBt() {
        return new HashSet<>(sp.getStringSet("excludedBt", new HashSet<>()));
    }

    public void setExcludedBt(Set<String> addrs) {
        sp.edit().putStringSet("excludedBt", new HashSet<>(addrs)).apply();
    }

    public String helperToken() {
        String t = sp.getString("token", null);
        if (t == null) {
            byte[] b = new byte[16];
            new SecureRandom().nextBytes(b);
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            t = sb.toString();
            sp.edit().putString("token", t).apply();
        }
        return t;
    }

    public void setHelperToken(String t) { sp.edit().putString("token", t).apply(); }

    public int helperPort() { return sp.getInt("port", 47231); }
    public void setHelperPort(int p) { sp.edit().putInt("port", p).apply(); }

    public boolean paired() { return sp.getBoolean("paired", false); }
    public void setPaired(boolean v) { sp.edit().putBoolean("paired", v).apply(); }

    /** 대기 규칙 지원 이어폰 종류: 권한 서버가 실제로 등록한 것 */
    public String helperSlots() { return sp.getString("helperSlots", ""); }
    public void setHelperSlots(String v) { sp.edit().putString("helperSlots", v).apply(); }

    /** 대기 규칙 지원 여부 미리 확인한 결과 (앱 권한 방식에서 확인) */
    public String probedSlots() { return sp.getString("probedSlots", null); }
    public void setProbedSlots(String v) { sp.edit().putString("probedSlots", v).apply(); }

    public String statusKind() { return sp.getString("statusKind", STATUS_OFF); }
    public void setStatusKind(String v) { sp.edit().putString("statusKind", v).apply(); }

    /** 앱 권한만으로 규칙 등록 가능 여부: -1 모름, 0 안 됨, 1 됨 */
    public int directOk() { return sp.getInt("directOk", -1); }
    public void setDirectOk(boolean v) { sp.edit().putInt("directOk", v ? 1 : 0).apply(); }

    /** 처음 설정 안내를 마쳤는지 */
    public boolean onboarded() { return sp.getBoolean("onboarded", false); }
    public void setOnboarded(boolean v) { sp.edit().putBoolean("onboarded", v).apply(); }

    /** 한 번이라도 본 블루투스 기기 (차량으로 보이면 처음 볼 때만 자동으로 뺌) */
    public Set<String> seenBt() { return new HashSet<>(sp.getStringSet("seenBt", new HashSet<>())); }
    public void setSeenBt(Set<String> v) { sp.edit().putStringSet("seenBt", new HashSet<>(v)).apply(); }

    /** 이 폰은 무선 디버깅을 끄면 권한 서버도 같이 꺼져서 켜 둬야 하는지 */
    public boolean keepAdbOn() { return sp.getBoolean("keepAdbOn", false); }
    public void setKeepAdbOn(boolean v) { sp.edit().putBoolean("keepAdbOn", v).apply(); }

    /** 권한 서버 유지를 위해 USB 디버깅을 켜 둘지 (사용자가 직접 끄면 false로 바뀜) */
    public boolean keepUsbDebugging() { return sp.getBoolean("keepUsb", true); }
    public void setKeepUsbDebugging(boolean v) { sp.edit().putBoolean("keepUsb", v).apply(); }

    /** 'C타입 이어폰 점검' 결과: "" 안 함, "ok|<기기 종류>" 성공, "fail|<기기 종류>|<이유>" 실패 */
    public String lateTest() { return sp.getString("lateTest", ""); }
    public void setLateTest(String v) { sp.edit().putString("lateTest", v).apply(); }

    /** 권한 서버를 못 켰을 때 모은 원인 기록 */
    public String lastDiag() { return sp.getString("lastDiag", ""); }
    public void setLastDiag(String v) {
        if (v != null && v.length() > 6000) v = v.substring(v.length() - 6000);
        sp.edit().putString("lastDiag", v == null ? "" : v).apply();
    }

    /** 이어폰을 빼서 음악이 멈추면 차에서 이어서 재생 */
    public boolean resumeOnUnplug() { return sp.getBoolean("resumeOnUnplug", true); }
    public void setResumeOnUnplug(boolean v) { sp.edit().putBoolean("resumeOnUnplug", v).apply(); }

    public String lastStatus() { return sp.getString("status", ""); }
    public void setLastStatus(String s) { sp.edit().putString("status", s).apply(); }

    /** 처음 설치 때 미리 넣어 둘 추천 앱 */
    public static final List<String> SUGGESTED = Arrays.asList(
            "com.spotify.music",
            "com.netflix.mediaclient",
            "com.google.android.youtube",
            "com.google.android.apps.youtube.music",
            "com.iloen.melon",
            "com.ktmusic.geniemusic",
            "skplanet.musicmate",
            "com.coupang.mobile.play",
            "net.cj.cjhv.gs.tving",
            "kr.co.captv.pooqV2",
            "com.disney.disneyplus",
            "com.wavve.wavve");
}
