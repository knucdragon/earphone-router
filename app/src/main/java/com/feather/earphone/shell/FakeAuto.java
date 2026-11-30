package com.feather.earphone.shell;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.os.Looper;

import com.feather.earphone.core.L;

import java.lang.reflect.Method;

/**
 * 점검용 '안드로이드 오토 흉내'. 권한 서버 안에서 돌아감.
 * 실제 오토처럼 미디어 소리 전체를 가상 장치(REMOTE_SUBMIX)로 가로채서 읽어 감.
 * 대기 규칙은 서버가 켜질 때 먼저 등록되므로, 이걸 켜면 '오토가 먼저 연결된 상태'와 같아짐.
 * 앱이 점검 중에 꺼져도 소리가 계속 막히지 않게, 60초 동안 연장 요청이 없으면 스스로 꺼짐.
 */
final class FakeAuto {
    private static final long KEEP_ALIVE_MS = 60_000;

    private static Object policy;
    private static Object mix;
    private static volatile AudioRecord sink;
    /** off / starting / on / nosink */
    private static volatile String state = "off";
    private static volatile long lastKeep;

    private FakeAuto() {
    }

    static String state() {
        return state;
    }

    /** 메인 스레드에서 부름 */
    static synchronized String start() {
        lastKeep = System.currentTimeMillis();
        if (policy != null) return "OK " + state;
        try {
            Class<?> ruleCls = Class.forName("android.media.audiopolicy.AudioMixingRule");
            Class<?> ruleBuilderCls = Class.forName("android.media.audiopolicy.AudioMixingRule$Builder");
            Class<?> mixCls = Class.forName("android.media.audiopolicy.AudioMix");
            Class<?> mixBuilderCls = Class.forName("android.media.audiopolicy.AudioMix$Builder");
            Class<?> policyCls = Class.forName("android.media.audiopolicy.AudioPolicy");
            Class<?> policyBuilderCls = Class.forName("android.media.audiopolicy.AudioPolicy$Builder");

            int matchUsage = ruleCls.getField("RULE_MATCH_ATTRIBUTE_USAGE").getInt(null);
            int loopBack = mixCls.getField("ROUTE_FLAG_LOOP_BACK").getInt(null);

            Object rb = ruleBuilderCls.getConstructor().newInstance();
            Method addMixRule = ruleBuilderCls.getMethod("addMixRule", int.class, Object.class);
            for (int usage : new int[]{AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME,
                    AudioAttributes.USAGE_UNKNOWN}) {
                addMixRule.invoke(rb, matchUsage, new AudioAttributes.Builder().setUsage(usage).build());
            }
            Object rule = ruleBuilderCls.getMethod("build").invoke(rb);
            AudioFormat fmt = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
            Object mb = mixBuilderCls.getConstructor(ruleCls).newInstance(rule);
            mixBuilderCls.getMethod("setFormat", AudioFormat.class).invoke(mb, fmt);
            mixBuilderCls.getMethod("setRouteFlags", int.class).invoke(mb, loopBack);
            Object m = mixBuilderCls.getMethod("build").invoke(mb);

            Object pb = policyBuilderCls.getConstructor(Context.class).newInstance((Context) null);
            policyBuilderCls.getMethod("addMix", mixCls).invoke(pb, m);
            policyBuilderCls.getMethod("setLooper", Looper.class).invoke(pb, Looper.getMainLooper());
            Object p = policyBuilderCls.getMethod("build").invoke(pb);

            Method reg = AudioManager.class.getDeclaredMethod("registerAudioPolicyStatic", policyCls);
            reg.setAccessible(true);
            int res = (Integer) reg.invoke(null, p);
            if (res != 0) {
                L.i("helper: fakeaa register failed " + res);
                return "FAIL register " + res;
            }
            policy = p;
            mix = m;
            state = "starting";
            L.i("helper: fakeaa registered");
            Thread t = new Thread(() -> readLoop(p, m, policyCls, mixCls), "fakeaa-sink");
            t.setDaemon(true);
            t.start();
            return "OK starting";
        } catch (Throwable t) {
            L.w("helper: fakeaa start failed", t);
            return "FAIL " + t.getClass().getSimpleName();
        }
    }

    /** 가로챈 소리를 읽어 감 (읽는 쪽이 있어야 가로채기가 켜짐) */
    private static void readLoop(Object p, Object m, Class<?> policyCls, Class<?> mixCls) {
        AudioRecord rec = null;
        for (int i = 0; i < 20 && rec == null && policy == p; i++) {
            try {
                AudioRecord r = (AudioRecord) policyCls.getMethod("createAudioRecordSink", mixCls).invoke(p, m);
                if (r != null && r.getState() == AudioRecord.STATE_INITIALIZED) {
                    r.startRecording();
                    if (r.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                        rec = r;
                        break;
                    }
                }
                if (r != null) r.release();
            } catch (Throwable t) {
                L.w("helper: fakeaa sink attempt " + i, t);
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                return;
            }
        }
        if (policy != p) {
            if (rec != null) rec.release();
            return;
        }
        if (rec == null) {
            state = "nosink";
            L.i("helper: fakeaa sink failed");
            return;
        }
        sink = rec;
        state = "on";
        L.i("helper: fakeaa on");
        byte[] buf = new byte[9600];
        while (sink == rec) {
            int n = rec.read(buf, 0, buf.length);
            if (n < 0) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }
    }

    /** 메인 스레드에서 부름 */
    static synchronized String stop() {
        AudioRecord r = sink;
        sink = null;
        if (r != null) {
            try {
                r.stop();
            } catch (Throwable ignored) {
            }
            r.release();
        }
        if (policy != null) {
            try {
                Method m = AudioManager.class.getDeclaredMethod("unregisterAudioPolicyAsyncStatic",
                        Class.forName("android.media.audiopolicy.AudioPolicy"));
                m.setAccessible(true);
                m.invoke(null, policy);
            } catch (Throwable t) {
                L.w("helper: fakeaa unregister failed", t);
            }
            policy = null;
            mix = null;
            L.i("helper: fakeaa off");
        }
        state = "off";
        return "OK off";
    }

    /** 2초마다 부름: 연장 요청이 끊기면 스스로 끔 */
    static void checkKeepAlive() {
        if (policy != null && System.currentTimeMillis() - lastKeep > KEEP_ALIVE_MS) {
            L.i("helper: fakeaa auto-stop (no keep-alive)");
            stop();
        }
    }
}
