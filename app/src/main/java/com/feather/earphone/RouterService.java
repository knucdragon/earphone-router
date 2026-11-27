package com.feather.earphone;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;

import com.feather.earphone.adb.AdbActions;
import com.feather.earphone.core.DevicePicker;
import com.feather.earphone.core.HelperClient;
import com.feather.earphone.core.L;
import com.feather.earphone.core.PolicyRouter;
import com.feather.earphone.core.Prefs;
import com.feather.earphone.core.SlotRouter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 상시 실행 서비스. 이어폰 연결 상태를 보고 규칙을 적용함.
 * 직접 방식이면 이 프로세스가 규칙을 들고 있고, 권한 서버 방식이면 서버에 규칙을 넘김.
 */
public class RouterService extends Service {
    public static final String ACTION_REFRESH = "com.feather.earphone.REFRESH";
    public static final String ACTION_STOP = "com.feather.earphone.STOP";
    public static final String ACTION_TONE = "com.feather.earphone.TONE";
    public static final String STATUS_CHANGED = "com.feather.earphone.STATUS";

    private static final String CHANNEL = "router";
    private static final int NID = 11;

    private final PolicyRouter direct = new PolicyRouter();
    private Handler worker;
    private HandlerThread workerThread;
    private AudioManager am;
    private Prefs prefs;
    private AudioDeviceCallback deviceCallback;
    private volatile String notifText = "준비 중";

    public static void refresh(Context c) {
        Intent i = new Intent(c, RouterService.class).setAction(ACTION_REFRESH);
        c.startForegroundService(i);
    }

    public static void playTone(Context c) {
        c.startForegroundService(new Intent(c, RouterService.class).setAction(ACTION_TONE));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        am = getSystemService(AudioManager.class);
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "이어폰 우선 동작", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        workerThread = new HandlerThread("router-worker");
        workerThread.start();
        worker = new Handler(workerThread.getLooper());
        deviceCallback = new AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
                schedule(300);
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
                schedule(300);
            }
        };
        am.registerAudioDeviceCallback(deviceCallback, new Handler(Looper.getMainLooper()));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        goForeground();
        String action = intent == null ? ACTION_REFRESH : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            prefs.setEnabled(false);
        } else if (ACTION_TONE.equals(action)) {
            worker.post(this::tone);
        }
        schedule(100);
        return START_STICKY;
    }

    private void goForeground() {
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NID, n);
        }
    }

    private Notification buildNotification() {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, RouterService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_earphone)
                .setContentTitle(prefs.enabled() ? "깃털 이어폰 켜짐" : "깃털 이어폰")
                .setContentText(notifText)
                .setStyle(new Notification.BigTextStyle().bigText(notifText))
                .setOngoing(true)
                .setContentIntent(open);
        if (prefs.enabled()) b.addAction(new Notification.Action.Builder(null, "끄기", stop).build());
        return b.build();
    }

    private void updateNotification(String text) {
        notifText = text;
        prefs.setLastStatus(text);
        getSystemService(NotificationManager.class).notify(NID, buildNotification());
        sendBroadcast(new Intent(STATUS_CHANGED).setPackage(getPackageName()));
    }

    private final Runnable applyTask = this::applyNow;

    private void schedule(long delayMs) {
        worker.removeCallbacks(applyTask);
        worker.postDelayed(applyTask, delayMs);
    }

    /** 고른 앱(+테스트 소리용 이 앱)의 uid 목록 */
    private int[] targetUids(List<String> names) {
        PackageManager pm = getPackageManager();
        List<Integer> uids = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (String pkg : prefs.targets()) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                uids.add(ai.uid);
                labels.add(pm.getApplicationLabel(ai).toString());
            } catch (PackageManager.NameNotFoundException ignored) {
                // 지워진 앱은 건너뜀
            }
        }
        if (names != null) names.addAll(labels);
        if (!uids.isEmpty()) uids.add(Process.myUid());
        int[] out = new int[uids.size()];
        for (int i = 0; i < out.length; i++) out[i] = uids.get(i);
        return out;
    }

    private void applyNow() {
        try {
            applyInner();
        } catch (Throwable t) {
            L.w("apply crashed", t);
            updateNotification("오류: " + t.getMessage());
        }
    }

    private void applyInner() {
        if (!prefs.enabled()) {
            direct.release();
            if (prefs.way() == Prefs.WAY_HELPER) {
                new HelperClient(prefs.helperToken(), prefs.helperPort()).set(0, null, new int[0]);
            }
            L.i("TESTRESULT disabled");
            updateNotification("꺼짐");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }
        List<String> names = new ArrayList<>();
        int[] uids = targetUids(names);
        int mode = prefs.deviceMode();
        String appNames = names.isEmpty() ? "고른 앱 없음" : String.join("·", names);

        if (prefs.way() == Prefs.WAY_UNKNOWN) {
            boolean ok = probeDirect();
            prefs.setWay(ok ? Prefs.WAY_DIRECT : Prefs.WAY_HELPER);
            L.i("TESTRESULT probe direct=" + ok);
        }

        if (prefs.way() == Prefs.WAY_DIRECT && prefs.probedSlots() == null && SlotRouter.supported()) {
            // 이 폰이 대기 규칙을 받아 주는지 한 번만 확인 (되면 무선 디버깅 방식을 권함)
            Set<Integer> present = new HashSet<>();
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) present.add(d.getType());
            String cap = SlotRouter.probe(present);
            prefs.setProbedSlots(cap);
            L.i("TESTRESULT slot probe=" + (cap.isEmpty() ? "-" : cap));
        }

        if (prefs.way() == Prefs.WAY_DIRECT) {
            AudioDeviceInfo dev = DevicePicker.pick(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS), mode,
                    prefs.excludedBt());
            PolicyRouter.Result r = direct.apply(getApplicationContext(), uids, dev, Looper.getMainLooper());
            L.i("TESTRESULT way=direct result=" + r + " device=" + DevicePicker.label(dev));
            if (!r.ok) {
                direct.release();
                if (probeDirect()) {
                    // 권한 문제는 아님. 막 연결된 이어폰이 아직 준비 안 된 경우가 많아서 잠시 뒤 다시 시도함.
                    updateNotification("이어폰 준비를 기다리는 중 (" + r.detail + ")");
                    schedule(3000);
                    return;
                }
                updateNotification("직접 방식이 안 돼서 무선 디버깅 방식으로 바꿔요 (" + r.detail + ")");
                prefs.setWay(Prefs.WAY_HELPER);
            } else {
                verifyAndReport(r, uids, appNames, dev, () -> {
                    direct.release();
                    L.i("TESTRESULT reregister " + direct.apply(getApplicationContext(), uids, dev,
                            Looper.getMainLooper()));
                });
                return;
            }
        }

        // 무선 디버깅 권한 서버 방식
        direct.release();
        String ensure = AdbActions.ensureHelper(this, true,
                () -> updateNotification("와이파이에 연결되면 자동으로 시작해요"));
        if (!ensure.startsWith("OK")) {
            L.i("TESTRESULT way=helper ensure=" + ensure);
            updateNotification(prefs.paired()
                    ? "권한 서버를 켜지 못했어요. 앱을 열어 확인해 주세요 (" + ensure + ")"
                    : "처음 한 번 무선 디버깅 설정이 필요해요. 앱을 열어 주세요");
            return;
        }
        HelperClient helper = new HelperClient(prefs.helperToken(), prefs.helperPort());
        String slots = helper.slots();
        if (slots != null) prefs.setHelperSlots(slots.equals("-") ? "" : slots);
        String res = helper.set(mode, prefs.excludedBt(), uids);
        L.i("TESTRESULT way=helper result=" + res);
        AudioDeviceInfo dev = DevicePicker.pick(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS), mode,
                prefs.excludedBt());
        if (res != null && res.startsWith("OK")) {
            HelperClient hc = new HelperClient(prefs.helperToken(), prefs.helperPort());
            boolean fresh = res.contains("registered");
            verifyAndReport(new PolicyRouter.Result(true, fresh ? "registered" : "unchanged"), uids, appNames, dev,
                    () -> L.i("TESTRESULT reregister " + hc.reapply()));
        } else {
            updateNotification("권한 서버 적용 실패: " + res);
        }
    }

    /** 이번 '오토가 먼저' 상황에서 이미 한 번 다시 등록했는지 */
    private boolean reRegistered;

    /**
     * 우리 규칙이 실제로 이기는지 확인함. 안드로이드 오토가 우리보다 먼저 규칙을 등록했으면 오토가 이김.
     * 이때는 한 번만 다시 등록해 보고(이어폰을 다시 연결한 경우 대비), 그래도 안 되면 오토가 다시 연결되길 기다림.
     * 오토가 다시 연결되면 오토 규칙이 우리 뒤로 가서 자동으로 적용됨.
     */
    private void verifyAndReport(PolicyRouter.Result r, int[] uids, String appNames, AudioDeviceInfo dev,
                                 Runnable reRegister) {
        if (dev == null || uids.length == 0) {
            reRegistered = false;
            updateNotification(describe(appNames, dev));
            return;
        }
        if (r.detail.startsWith("registered")) reRegistered = true; // 방금 새로 등록했으면 또 할 필요 없음
        int routed = probeRoute();
        L.i("TESTRESULT verify routed=" + routed + " want=" + dev.getType());
        if (routed == dev.getType()) {
            reRegistered = false;
            updateNotification(describe(appNames, dev));
            return;
        }
        if (!reRegistered) {
            reRegistered = true;
            reRegister.run();
            routed = probeRoute();
            L.i("TESTRESULT verify-after-reregister routed=" + routed);
            if (routed == dev.getType()) {
                updateNotification(describe(appNames, dev));
                return;
            }
        }
        L.i("TESTRESULT verify=aa_first");
        updateNotification("안드로이드 오토가 이어폰보다 먼저 연결돼서 아직 차로 나가요. "
                + "오토를 한 번 다시 연결하면(차 화면에서 연결 해제 후 다시 연결) 바로 "
                + DevicePicker.label(dev) + "로 바뀌어요. 다음부터는 이어폰을 먼저 연결하고 시동을 켜 주세요.");
        schedule(10000);
    }

    /** 이 앱에서 소리 없는 짧은 소리를 내 보고 실제로 어느 기기로 나가는지 확인 */
    private int probeRoute() {
        int rate = 48000;
        short[] silence = new short[rate / 4];
        AudioTrack t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(silence.length * 2)
                .build();
        int type = -1;
        try {
            t.write(silence, 0, silence.length);
            t.play();
            for (int i = 0; i < 5 && type == -1; i++) {
                Thread.sleep(80);
                AudioDeviceInfo d = t.getRoutedDevice();
                if (d != null) type = d.getType();
            }
        } catch (Exception e) {
            L.w("probeRoute failed", e);
        } finally {
            t.release();
        }
        return type;
    }

    private String describe(String appNames, AudioDeviceInfo dev) {
        if (dev == null) return appNames + " · 이어폰을 연결하면 이어폰으로 보내요";
        return appNames + " → " + DevicePicker.label(dev);
    }

    /** 앱 권한만으로 규칙 등록이 되는지 확인 (이 앱 소리만 폰 스피커로 보내 보고 바로 지움) */
    private boolean probeDirect() {
        AudioDeviceInfo speaker = DevicePicker.pick(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS),
                DevicePicker.MODE_SPEAKER_TEST, null);
        if (speaker == null) return false;
        PolicyRouter probe = new PolicyRouter();
        PolicyRouter.Result r = probe.apply(getApplicationContext(), new int[]{Process.myUid()}, speaker,
                Looper.getMainLooper());
        probe.release();
        L.i("probe: " + r);
        return r.ok;
    }

    /** 확인용 소리 (도-미-솔). 이 앱도 규칙에 들어 있어서, 규칙이 통하면 이어폰에서 들림. */
    private void tone() {
        int rate = 48000;
        int[] notes = {523, 659, 784};
        int perNote = rate / 4;
        short[] pcm = new short[perNote * notes.length];
        for (int n = 0; n < notes.length; n++) {
            for (int i = 0; i < perNote; i++) {
                double env = Math.min(1.0, Math.min(i, perNote - i) / 2000.0);
                pcm[n * perNote + i] = (short) (Math.sin(2 * Math.PI * notes[n] * i / rate) * 9000 * env);
            }
        }
        AudioTrack t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.length * 2)
                .build();
        t.write(pcm, 0, pcm.length);
        t.play();
        try {
            Thread.sleep(400);
            AudioDeviceInfo routed = t.getRoutedDevice();
            L.i("TESTRESULT tone routed=" + (routed == null ? -1 : routed.getType()));
            Thread.sleep(600);
        } catch (InterruptedException ignored) {
        }
        t.release();
    }

    @Override
    public void onDestroy() {
        am.unregisterAudioDeviceCallback(deviceCallback);
        direct.release();
        workerThread.quitSafely();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
