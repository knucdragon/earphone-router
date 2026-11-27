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
