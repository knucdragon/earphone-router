package com.feather.earphone.core;

import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.os.Build;
import android.os.Looper;
import android.util.Pair;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 대기 규칙 (권한 서버 전용, 안드로이드 15 이상).
 *
 * 이어폰 종류별로 "아무 앱도 해당 안 됨" 규칙을 오토보다 먼저 등록해 두고,
 * 이어폰이 연결되면 규칙 내용만 고른 앱으로 바꿈(updateMixingRules). 등록 순서가 그대로라서
 * 오토가 먼저 연결돼 있어도 이어폰 쪽 규칙이 이김. 이어폰이 빠지면 다시 빈 규칙으로 바꿔 차로 돌려보냄.
 *
 * 이어폰이 없을 때 등록되려면 폰의 기본 출력이 그 이어폰 종류를 지원해야 함(기기마다 다름).
 * 등록이 안 되는 종류는 기존 방식(연결될 때 등록)으로 처리함.
 */
public final class SlotRouter {
    /** 아무 앱과도 맞지 않는 uid (빈 규칙용) */
    private static final int NOBODY_UID = 0x7ffffff0;

    public static final class Slot {
        public final int type;
        Object policy;
        Object mix;
        boolean active;
        String key = "none";

        Slot(int type) {
            this.type = type;
        }
    }

    private final List<Slot> slots = new ArrayList<>();

    public static boolean supported() {
        if (Build.VERSION.SDK_INT < 35) return false;
        try {
            Class.forName("android.media.audiopolicy.AudioPolicy").getMethod("updateMixingRules", List.class);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 이어폰 종류 우선순위 (유선 먼저) */
    public static int[] earphoneTypes() {
        return new int[]{
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                26 /* TYPE_BLE_HEADSET */};
    }

    /**
     * 지금 연결돼 있지 않은 종류만 대기 규칙으로 등록함 (연결돼 있는 종류는 기기 전용 출력에 묶여서
     * 나중에 빠지면 쓸 수 없게 되므로 제외).
     */
    public synchronized void init(int[] types, Set<Integer> presentTypes) {
        if (!supported()) return;
        for (int type : types) {
            if (presentTypes.contains(type) || find(type) != null) continue;
            Slot s = new Slot(type);
            try {
                Object rule = rule(new int[]{NOBODY_UID});
                Object mix = buildMix(rule, type);
                Class<?> mixCls = Class.forName("android.media.audiopolicy.AudioMix");
                Class<?> pbCls = Class.forName("android.media.audiopolicy.AudioPolicy$Builder");
                Object pb = pbCls.getConstructor(android.content.Context.class)
                        .newInstance((android.content.Context) null);
                pbCls.getMethod("addMix", mixCls).invoke(pb, mix);
                pbCls.getMethod("setLooper", Looper.class).invoke(pb, Looper.getMainLooper());
                Object policy = pbCls.getMethod("build").invoke(pb);
                Method reg = AudioManager.class.getDeclaredMethod("registerAudioPolicyStatic",
                        Class.forName("android.media.audiopolicy.AudioPolicy"));
                reg.setAccessible(true);
                int res = (Integer) reg.invoke(null, policy);
                if (res == 0) {
                    s.policy = policy;
                    s.mix = mix;
                    slots.add(s);
                }
                L.i("slot: register type=" + type + " result=" + res);
            } catch (Throwable t) {
                L.w("slot: register failed type=" + type, t);
            }
        }
    }

    /** 등록한 대기 규칙을 모두 지움 */
    public synchronized void release() {
        for (Slot sl : slots) {
            try {
                Method m = AudioManager.class.getDeclaredMethod("unregisterAudioPolicyAsyncStatic",
                        Class.forName("android.media.audiopolicy.AudioPolicy"));
                m.setAccessible(true);
                m.invoke(null, sl.policy);
            } catch (Throwable t) {
                L.w("slot: unregister failed", t);
            }
        }
        slots.clear();
    }

    /**
     * 이 폰이 이어폰 없이도 대기 규칙을 받아 주는지 확인만 하고 바로 지움 (앱 권한 방식에서 씀).
     * 규칙 내용 바꾸기는 시스템 권한이 있어야 해서 실제 사용은 권한 서버 방식에서만 가능함.
     */
    public static String probe(Set<Integer> presentTypes) {
        SlotRouter r = new SlotRouter();
        r.init(earphoneTypes(), presentTypes);
        String cap = r.capability();
        r.release();
        return cap;
    }

    /** 대기 규칙이 등록된 이어폰 종류 (쉼표 구분) */
    public synchronized String capability() {
        StringBuilder cap = new StringBuilder();
        for (Slot sl : slots) {
            if (cap.length() > 0) cap.append(',');
            cap.append(sl.type);
        }
        return cap.toString();
    }

    public synchronized Slot find(int type) {
        for (Slot s : slots) if (s.type == type) return s;
        return null;
    }

    /**
     * target 종류의 대기 규칙만 고른 앱으로 채우고 나머지는 비움.
     *
     * @return 대기 규칙으로 처리했으면 true (target이 없거나 대기 규칙이 없는 종류면 false)
     */
    public synchronized boolean route(Integer targetType, int[] uids) {
        boolean handled = false;
        int[] sorted = uids.clone();
        java.util.Arrays.sort(sorted);
        for (Slot s : slots) {
            boolean want = targetType != null && s.type == targetType && uids.length > 0;
            String key = want ? java.util.Arrays.toString(sorted) : "none";
            if (key.equals(s.key)) {
                if (want) handled = true;
                continue;
            }
            try {
                int res = update(s, want ? uids : new int[]{NOBODY_UID});
                if (res == 0) {
                    s.active = want;
                    s.key = key;
                    // 실제로 바뀐 경우만 '대기 규칙으로 처리함' (실패하면 기기를 콕 집은 규칙으로 대신함)
                    if (want) handled = true;
                }
                L.i("slot: update type=" + s.type + " active=" + want + " result=" + res);
            } catch (Throwable t) {
                L.w("slot: update failed type=" + s.type, t);
            }
        }
        return handled;
    }

    private static int update(Slot s, int[] uids) throws Exception {
        Object rule = rule(uids);
        Class<?> policyCls = Class.forName("android.media.audiopolicy.AudioPolicy");
        List<Pair<Object, Object>> list = new ArrayList<>();
        list.add(new Pair<>(s.mix, rule));
        return (Integer) policyCls.getMethod("updateMixingRules", List.class).invoke(s.policy, list);
    }

    private static Object rule(int[] uids) throws Exception {
        Class<?> ruleCls = Class.forName("android.media.audiopolicy.AudioMixingRule");
        Class<?> rbCls = Class.forName("android.media.audiopolicy.AudioMixingRule$Builder");
        int matchUid = ruleCls.getField("RULE_MATCH_UID").getInt(null);
        Object rb = rbCls.getConstructor().newInstance();
        Method add = rbCls.getMethod("addMixRule", int.class, Object.class);
        Set<Integer> seen = new HashSet<>();
        for (int u : uids) if (seen.add(u)) add.invoke(rb, matchUid, Integer.valueOf(u));
        return rbCls.getMethod("build").invoke(rb);
    }

    private static Object buildMix(Object rule, int type) throws Exception {
        Class<?> ruleCls = Class.forName("android.media.audiopolicy.AudioMixingRule");
        Class<?> mixCls = Class.forName("android.media.audiopolicy.AudioMix");
        Class<?> mbCls = Class.forName("android.media.audiopolicy.AudioMix$Builder");
        int render = mixCls.getField("ROUTE_FLAG_RENDER").getInt(null);
        int nativeType = (Integer) AudioDeviceInfo.class.getMethod("convertDeviceTypeToInternalDevice", int.class)
                .invoke(null, type);
        AudioFormat fmt = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
        Object mb = mbCls.getConstructor(ruleCls).newInstance(rule);
        mbCls.getMethod("setRouteFlags", int.class).invoke(mb, render);
        mbCls.getMethod("setFormat", AudioFormat.class).invoke(mb, fmt);
        // 주소를 비워 두면 그 종류의 어떤 기기든 연결되면 맞춰짐
        mbCls.getMethod("setDevice", int.class, String.class).invoke(mb, nativeType, "");
        return mbCls.getMethod("build").invoke(mb);
    }
}
