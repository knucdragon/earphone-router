package com.feather.earphone.core;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.os.Looper;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * 안드로이드 오디오 정책(AudioPolicy)에 "이 앱(uid) 소리는 이 기기로" 규칙을 등록함.
 * 녹음이 아니라 소리가 나가는 길 자체를 바꾸는 방식(ROUTE_FLAG_RENDER).
 * 숨은 시스템 API라서 모두 리플렉션으로 부름. 앱(직접 방식)과 권한 서버(셸 권한)가 같이 씀.
 */
public final class PolicyRouter {

    public static final class Result {
        public final boolean ok;
        public final String detail;

        public Result(boolean ok, String detail) {
            this.ok = ok;
            this.detail = detail;
        }

        @Override
        public String toString() {
            return (ok ? "OK " : "FAIL ") + detail;
        }
    }

    private Object policy;
    private String appliedKey = "";

    public synchronized boolean isActive() {
        return policy != null;
    }

    public synchronized String appliedKey() {
        return appliedKey;
    }

    /**
     * 규칙을 새로 적용함. uids가 비었거나 device가 없으면 규칙을 지움(원래대로 재생).
     *
     * @param context 앱에서는 앱 Context, 권한 서버에서는 null
     */
    public synchronized Result apply(Context context, int[] uids, AudioDeviceInfo device, Looper looper) {
        int[] sorted = uids == null ? new int[0] : uids.clone();
        Arrays.sort(sorted);
        String key = Arrays.toString(sorted) + "@" + (device == null ? "none" : DevicePicker.key(device));
        if (key.equals(appliedKey) && (policy != null || device == null || sorted.length == 0)) {
            return new Result(true, "unchanged " + key);
        }
        release();
        if (sorted.length == 0 || device == null) {
            appliedKey = key;
            return new Result(true, "cleared");
        }
        try {
            Object p = build(context, sorted, device, looper);
            int res = register(p);
            if (res != 0) {
                return new Result(false, "register returned " + res);
            }
            policy = p;
            appliedKey = key;
            return new Result(true, "registered " + key);
        } catch (Throwable t) {
            Throwable c = t instanceof InvocationTargetException && t.getCause() != null ? t.getCause() : t;
            L.w("apply failed", c);
            return new Result(false, c.getClass().getSimpleName() + ": " + c.getMessage());
        }
    }

    public synchronized void release() {
        if (policy != null) {
            try {
                Method m = AudioManager.class.getDeclaredMethod("unregisterAudioPolicyAsyncStatic",
                        Class.forName("android.media.audiopolicy.AudioPolicy"));
                m.setAccessible(true);
                m.invoke(null, policy);
            } catch (Throwable t) {
                L.w("unregister failed", t);
            }
            policy = null;
        }
        appliedKey = "";
    }

    private static Object build(Context context, int[] uids, AudioDeviceInfo device, Looper looper)
            throws Exception {
        Class<?> ruleCls = Class.forName("android.media.audiopolicy.AudioMixingRule");
        Class<?> ruleBuilderCls = Class.forName("android.media.audiopolicy.AudioMixingRule$Builder");
        Class<?> mixCls = Class.forName("android.media.audiopolicy.AudioMix");
        Class<?> mixBuilderCls = Class.forName("android.media.audiopolicy.AudioMix$Builder");
        Class<?> policyBuilderCls = Class.forName("android.media.audiopolicy.AudioPolicy$Builder");

        int ruleMatchUid = ruleCls.getField("RULE_MATCH_UID").getInt(null);
        int routeFlagRender = mixCls.getField("ROUTE_FLAG_RENDER").getInt(null);

        AudioFormat format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(48000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build();

        Object policyBuilder = policyBuilderCls.getConstructor(Context.class).newInstance(context);
        Method addMix = policyBuilderCls.getMethod("addMix", mixCls);
        Method addMixRule = ruleBuilderCls.getMethod("addMixRule", int.class, Object.class);

        // 앱마다 규칙을 하나씩 만듦 (한 규칙 안에 uid 여러 개를 넣는 것보다 확실함)
        for (int uid : uids) {
            Object ruleBuilder = ruleBuilderCls.getConstructor().newInstance();
            addMixRule.invoke(ruleBuilder, ruleMatchUid, Integer.valueOf(uid));
            Object rule = ruleBuilderCls.getMethod("build").invoke(ruleBuilder);

            Object mixBuilder = mixBuilderCls.getConstructor(ruleCls).newInstance(rule);
            mixBuilderCls.getMethod("setRouteFlags", int.class).invoke(mixBuilder, routeFlagRender);
            mixBuilderCls.getMethod("setFormat", AudioFormat.class).invoke(mixBuilder, format);
            mixBuilderCls.getMethod("setDevice", AudioDeviceInfo.class).invoke(mixBuilder, device);
            Object mix = mixBuilderCls.getMethod("build").invoke(mixBuilder);
            addMix.invoke(policyBuilder, mix);
        }
        Looper l = looper != null ? looper : Looper.getMainLooper();
        if (l != null) {
            policyBuilderCls.getMethod("setLooper", Looper.class).invoke(policyBuilder, l);
        }
        return policyBuilderCls.getMethod("build").invoke(policyBuilder);
    }

    private static int register(Object policy) throws Exception {
        Class<?> policyCls = Class.forName("android.media.audiopolicy.AudioPolicy");
        Method m = AudioManager.class.getDeclaredMethod("registerAudioPolicyStatic", policyCls);
        m.setAccessible(true);
        return (Integer) m.invoke(null, policy);
    }

    /** 앱 권한만으로 규칙 등록이 되는지 확인 (이 앱 소리만 폰 스피커로 보내 보고 바로 지움) */
    public static boolean probeDirect(Context ctx) {
        AudioManager am = ctx.getSystemService(AudioManager.class);
        AudioDeviceInfo speaker = DevicePicker.pick(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS),
                DevicePicker.MODE_SPEAKER_TEST, null);
        if (speaker == null) return false;
        PolicyRouter probe = new PolicyRouter();
        Result r = probe.apply(ctx.getApplicationContext(), new int[]{android.os.Process.myUid()}, speaker,
                Looper.getMainLooper());
        probe.release();
        L.i("probe: " + r);
        return r.ok;
    }

    /** 권한 서버처럼 Context가 없을 때 쓰는 출력 기기 목록. */
    public static AudioDeviceInfo[] outputDevicesStatic() {
        try {
            Method m = AudioManager.class.getMethod("getDevicesStatic", int.class);
            return (AudioDeviceInfo[]) m.invoke(null, AudioManager.GET_DEVICES_OUTPUTS);
        } catch (Throwable t) {
            L.w("getDevicesStatic failed", t);
            return new AudioDeviceInfo[0];
        }
    }
}
