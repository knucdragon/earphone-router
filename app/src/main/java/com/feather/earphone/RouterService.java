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
import android.database.ContentObserver;
import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;

import com.feather.earphone.adb.AdbActions;
import com.feather.earphone.core.DevicePicker;
import com.feather.earphone.core.HelperClient;
import com.feather.earphone.core.HelperProtocol;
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
 * 앱 권한 방식이면 이 프로세스가 규칙을 들고 있고, 권한 서버 방식이면 서버에 규칙을 넘김.
 * 권한 서버를 못 켜는 동안(재부팅 직후 와이파이 없음 등)에는 앱 권한 방식으로 대신 동작함.
 */
public class RouterService extends Service {
    public static final String ACTION_REFRESH = "com.feather.earphone.REFRESH";
    public static final String ACTION_STOP = "com.feather.earphone.STOP";
    public static final String ACTION_TONE = "com.feather.earphone.TONE";
    public static final String STATUS_CHANGED = "com.feather.earphone.STATUS";
    /** 자동 테스트용: USB 디버깅이 꺼진/켜진 상황을 흉내 냄 (extra "on") */
    public static final String ACTION_USB_TEST = "com.feather.earphone.USB_TEST";

    private static final String CHANNEL = "router";
    private static final int NID = 11;
    /** 바로 알아야 하는 알림(권한 서버가 꺼짐 등). 상시 알림과 달리 소리·진동이 남 */
    private static final String ALERT_CHANNEL = "alert";
    private static final int ALERT_NID = 12;
    /** 권한 서버가 살아 있는지 주기적으로 확인 (오토 연결 전에 알아야 고칠 수 있음) */
    private static final long HEALTH_MS = 10 * 60_000L;
    private static final int MAX_DEVICE_RETRY = 5;

    private final PolicyRouter direct = new PolicyRouter();
    private Handler worker;
    private HandlerThread workerThread;
    private AudioManager am;
    private Prefs prefs;
    private AudioDeviceCallback deviceCallback;
    private ConnectivityManager.NetworkCallback wifiCallback;
    private volatile String notifText = "준비 중";
    private ContentObserver adbObserver;
    private ContentObserver usbObserver;
    private int deviceRetry;
    /** 이번 '오토가 먼저' 상황에서 이미 한 번 다시 등록했는지 */
    private boolean reRegistered;
    /** 권한 서버 자동 시작: 와이파이 망마다 몇 번까지만 시도 (허용 안 된 망에서 허용 창이 계속 뜨지 않게) */
    private volatile Network helperNet;
    private volatile int helperTries;
    private volatile boolean helperUntrusted;
    private volatile boolean helperUp;
    /** 알림에 '무선 디버깅 켜기' 버튼을 보일지 */
    private volatile boolean devAction;
    private int lastWay = -1;
    private int verifyUnknown;
    /** 이어폰을 뺐을 때 이어서 재생할지 판단용: 음악이 마지막으로 멈춘 시각 */
    private volatile long musicStoppedAt;
    private volatile boolean musicWasActive;
    private AudioManager.AudioPlaybackCallback playbackCallback;

    public static void refresh(Context c) {
        start(c, ACTION_REFRESH);
    }

    public static void playTone(Context c) {
        start(c, ACTION_TONE);
    }

    private static void start(Context c, String action) {
        try {
            c.startForegroundService(new Intent(c, RouterService.class).setAction(action));
        } catch (Exception e) {
            // 앱이 뒤에 있을 때 시스템이 막는 경우 (이미 실행 중이면 다음 기회에 반영됨)
            L.w("service start blocked: " + action, e);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        am = getSystemService(AudioManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "이어폰 우선 동작", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        NotificationChannel alert = new NotificationChannel(ALERT_CHANNEL, "꼭 알아야 하는 알림",
                NotificationManager.IMPORTANCE_DEFAULT);
        alert.setDescription("권한 서버가 꺼졌을 때처럼 차에 타기 전에 고쳐야 하는 일");
        getSystemService(NotificationManager.class).createNotificationChannel(alert);
        workerThread = new HandlerThread("router-worker");
        workerThread.start();
        worker = new Handler(workerThread.getLooper());
        deviceCallback = new AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
                deviceRetry = 0;
                schedule(300);
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
                deviceRetry = 0;
                boolean earphone = false;
                for (AudioDeviceInfo d : removed) {
                    int k = DevicePicker.kind(d.getType());
                    if (k <= 3 && !DevicePicker.isExcluded(d, prefs.excludedBt())) earphone = true;
                }
                schedule(300);
                if (earphone) maybeResumeInCar();
            }
        };
        playbackCallback = new AudioManager.AudioPlaybackCallback() {
            @Override
            public void onPlaybackConfigChanged(List<android.media.AudioPlaybackConfiguration> configs) {
                boolean active = am.isMusicActive();
                if (musicWasActive && !active) musicStoppedAt = System.currentTimeMillis();
                musicWasActive = active;
            }
        };
        am.registerAudioPlaybackCallback(playbackCallback, new Handler(Looper.getMainLooper()));
        am.registerAudioDeviceCallback(deviceCallback, new Handler(Looper.getMainLooper()));
        // 인터넷 되는 와이파이에 새로 연결되면 권한 서버를 다시 켜 봄 (재부팅 직후 대비)
        wifiCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                if (helperUp || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return;
                if (network.equals(helperNet)) return;
                if (prefs.way() == Prefs.WAY_HELPER && prefs.enabled() && prefs.paired()) schedule(2000);
            }
        };
        try {
            getSystemService(ConnectivityManager.class).registerNetworkCallback(
                    new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                    wifiCallback);
        } catch (Exception e) {
            L.w("wifi callback failed", e);
        }
        // 사용자가 무선 디버깅을 직접 켜면(허용 창에서 '허용' 포함) 바로 권한 서버를 띄움
        adbObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                if (System.currentTimeMillis() - AdbActions.lastSelfToggle < 15_000) return;
                if (helperUp || !AdbActions.wirelessDebuggingOn(RouterService.this)) return;
                if (prefs.way() == Prefs.WAY_HELPER && prefs.enabled() && prefs.paired()) {
                    helperUntrusted = false;
                    helperTries = 0;
                    schedule(1500);
                }
            }
        };
        getContentResolver().registerContentObserver(Settings.Global.getUriFor("adb_wifi_enabled"), false,
                adbObserver);
        // USB 디버깅이 꺼지면 권한 서버도 같이 꺼짐 → 바로 알림. 다시 켜지면 권한 서버를 다시 켬.
        // 사용자가 직접 끈 경우는 그 뜻을 기억함 (끈 걸 앱이 다시 켜지 않게). 보안 위험 자동 차단이 끈 경우는 제외.
        usbObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                if (System.currentTimeMillis() - AdbActions.lastSelfToggle < 15_000) return;
                onUsbDebuggingChanged(AdbActions.usbDebuggingOn(RouterService.this), false);
            }
        };
        getContentResolver().registerContentObserver(Settings.Global.getUriFor(Settings.Global.ADB_ENABLED), false,
                usbObserver);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        goForeground();
        String action = intent == null ? ACTION_REFRESH : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            prefs.setEnabled(false);
        } else if (ACTION_TONE.equals(action)) {
            worker.post(this::tone);
        } else if (ACTION_USB_TEST.equals(action)) {
            onUsbDebuggingChanged(intent.getBooleanExtra("on", true), true);
        }
        worker.removeCallbacks(healthTask);
        worker.postDelayed(healthTask, HEALTH_MS);
        deviceRetry = 0;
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
        PendingIntent tone = PendingIntent.getService(this, 2,
                new Intent(this, RouterService.class).setAction(ACTION_TONE), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_earphone)
                .setContentTitle(prefs.enabled() ? "깃털 이어폰 켜짐" : "깃털 이어폰")
                .setContentText(notifText)
                .setStyle(new Notification.BigTextStyle().bigText(notifText))
                .setOngoing(true)
                .setContentIntent(open);
        if (prefs.enabled()) {
            b.addAction(new Notification.Action.Builder(null, "확인 소리", tone).build());
            b.addAction(new Notification.Action.Builder(null, "끄기", stop).build());
        }
        if (devAction) {
            PendingIntent dev = PendingIntent.getActivity(this, 3,
                    new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(null, "무선 디버깅 켜기", dev).build());
        }
        return b.build();
    }

    /** @param kind 화면 표시용 상태 종류 (Prefs.STATUS_*) */
    private void updateNotification(String kind, String text) {
        notifText = text;
        prefs.setLastStatus(text);
        prefs.setStatusKind(kind);
        getSystemService(NotificationManager.class).notify(NID, buildNotification());
        sendBroadcast(new Intent(STATUS_CHANGED).setPackage(getPackageName()));
    }

    private final Runnable applyTask = this::applyNow;

    private void schedule(long delayMs) {
        worker.removeCallbacks(applyTask);
        worker.postDelayed(applyTask, delayMs);
    }

    /** 고른 앱(+확인 소리용 이 앱)의 uid 목록 */
    private int[] targetUids(List<String> names) {
        PackageManager pm = getPackageManager();
        List<Integer> uids = new ArrayList<>();
        for (String pkg : prefs.targets()) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                uids.add(ai.uid);
                names.add(pm.getApplicationLabel(ai).toString());
            } catch (PackageManager.NameNotFoundException ignored) {
                // 지워진 앱은 건너뜀
            }
        }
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
            updateNotification(Prefs.STATUS_WARN, "오류가 났어요: " + t.getMessage());
        }
    }

    private AudioDeviceInfo pickDevice() {
        return DevicePicker.pick(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS), prefs.deviceMode(),
                prefs.excludedBt());
    }

    /** 앱 권한만으로 규칙 등록이 되는지 (결과는 저장해 두고 다시 씀) */
    private boolean directOk() {
        int cached = prefs.directOk();
        if (cached >= 0) return cached == 1;
        boolean ok = PolicyRouter.probeDirect(this);
        prefs.setDirectOk(ok);
        L.i("TESTRESULT probe direct=" + ok);
        return ok;
    }

    /** 처음 보는 블루투스 기기가 차량처럼 보이면 '이어폰 아님'으로 빼 둠 (사용자가 다시 넣을 수 있음) */
    private void autoExcludeCars() {
        Set<String> seen = prefs.seenBt();
        Set<String> ex = prefs.excludedBt();
        boolean changed = false;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (!DevicePicker.isBluetooth(d.getType())) continue;
            String id = DevicePicker.btId(d);
            if (!seen.add(id)) continue;
            changed = true;
            if (DevicePicker.looksLikeCar(d.getProductName())) {
                ex.add(id);
                L.i("TESTRESULT auto-excluded car bluetooth " + d.getProductName());
            }
        }
        if (changed) {
            prefs.setSeenBt(seen);
            prefs.setExcludedBt(ex);
        }
    }

    private void applyInner() {
        HelperClient helper = new HelperClient(prefs.helperToken(), prefs.helperPort());
        if (!prefs.enabled()) {
            direct.release();
            helper.set(0, null, new int[0]);
            L.i("TESTRESULT disabled");
            devAction = false;
            updateNotification(Prefs.STATUS_OFF, "꺼짐");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }
        autoExcludeCars();
        List<String> names = new ArrayList<>();
        int[] uids = targetUids(names);
        String appNames = names.isEmpty() ? "고른 앱 없음" : String.join("·", names);

        if (prefs.way() == Prefs.WAY_UNKNOWN) {
            prefs.setWay(directOk() ? Prefs.WAY_DIRECT : Prefs.WAY_HELPER);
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
            if (lastWay != Prefs.WAY_DIRECT && prefs.paired()) {
                // 무선 디버깅 방식에서 바꾼 경우: 권한 서버에 남은 규칙을 지움 (서버는 켜 둠)
                helper.set(0, null, new int[0]);
            }
            lastWay = Prefs.WAY_DIRECT;
            devAction = false;
            applyDirect(uids, appNames, null);
            return;
        }
        lastWay = Prefs.WAY_HELPER;

        // ── 무선 디버깅 권한 서버 방식 ──
        if (helper.ping() != HelperProtocol.VERSION) {
            helperUp = false;
            String ensure = tryStartHelper();
            L.i("TESTRESULT way=helper ensure=" + ensure);
            if (!ensure.startsWith("OK")) {
                String why;
                String kind = Prefs.STATUS_WAIT;
                boolean retry = false;
                devAction = false;
                if (ensure.contains("not paired")) {
                    why = "처음 한 번 무선 디버깅 설정이 필요해요. 앱을 열어 주세요";
                    kind = Prefs.STATUS_WARN;
                } else if (ensure.contains("no wifi")) {
                    why = "와이파이에 연결되면 권한 서버를 켜요";
                } else if (ensure.contains("untrusted")) {
                    why = "이 와이파이는 무선 디버깅이 허용되지 않았어요. 허용 창이 뜨면 '이 네트워크에서 항상 허용'을 눌러 주세요";
                    devAction = true;
                } else if (ensure.contains("wireless debugging off")) {
                    why = "권한 서버를 켜려면 개발자 옵션에서 '무선 디버깅'을 한 번 켜 주세요";
                    devAction = true;
                } else if (ensure.contains("gave up")) {
                    why = "권한 서버를 켜지 못했어요. 앱에서 다시 시도할 수 있어요";
                    kind = Prefs.STATUS_WARN;
                } else {
                    why = "권한 서버를 켜지 못했어요. 잠시 뒤 다시 시도해요";
                    retry = true;
                }
                // 그동안은 앱 권한 방식으로라도 동작
                if (directOk()) {
                    applyDirect(uids, appNames, why);
                } else {
                    direct.release();
                    updateNotification(kind, why);
                }
                if (retry) schedule(30_000);
                return;
            }
        }
        helperUp = true;
        helperTries = 0;
        devAction = false;
        direct.release();
        String slots = helper.slots();
        if (slots != null) prefs.setHelperSlots(slots.equals("-") ? "" : slots);
        String res = helper.set(prefs.deviceMode(), prefs.excludedBt(), uids);
        L.i("TESTRESULT way=helper result=" + res);
        AudioDeviceInfo dev = pickDevice();
        if (res != null && res.startsWith("OK")) {
            boolean fresh = res.contains("registered");
            verifyAndReport(new PolicyRouter.Result(true, fresh ? "registered" : "unchanged"), uids, appNames, dev,
                    () -> L.i("TESTRESULT reregister " + helper.reapply()), null);
        } else {
            updateNotification(Prefs.STATUS_WARN, "권한 서버 적용 실패: " + res);
            schedule(10_000);
        }
    }

    /** 권한 서버를 켜 봄. 같은 와이파이에서는 3번까지만, 허용 안 된 와이파이에서는 다시 시도하지 않음. */
    private String tryStartHelper() {
        if (!prefs.paired()) return "FAIL not paired";
        Network net = AdbActions.wifiNetwork(this, true);
        if (net == null) return "FAIL no wifi";
        if (!net.equals(helperNet)) {
            helperNet = net;
            helperTries = 0;
            helperUntrusted = false;
        }
        if (helperUntrusted) return "FAIL untrusted network";
        if (helperTries >= 3) return "FAIL gave up";
        helperTries++;
        updateNotification(Prefs.STATUS_WAIT, "권한 서버를 켜는 중…");
        String r = AdbActions.ensureHelper(this, false);
        if (r.contains("untrusted")) helperUntrusted = true;
        return r;
    }

    /**
     * 앱 권한 방식으로 적용.
     *
     * @param note 권한 서버 대신 동작 중일 때 덧붙일 설명 (없으면 null)
     */
    private void applyDirect(int[] uids, String appNames, String note) {
        AudioDeviceInfo dev = pickDevice();
        PolicyRouter.Result r = direct.apply(getApplicationContext(), uids, dev, Looper.getMainLooper());
        L.i("TESTRESULT way=direct result=" + r + " device=" + DevicePicker.label(dev));
        if (!r.ok) {
            direct.release();
            boolean permissionOk = PolicyRouter.probeDirect(this);
            if (permissionOk && deviceRetry < MAX_DEVICE_RETRY) {
                // 권한 문제는 아님. 막 연결된 이어폰이 아직 준비 안 된 경우가 많아서 잠시 뒤 다시 시도함
                deviceRetry++;
                updateNotification(Prefs.STATUS_WAIT, "이어폰 준비를 기다리는 중…");
                schedule(3000);
                return;
            }
            if (!permissionOk) {
                prefs.setDirectOk(false);
                if (note == null) {
                    prefs.setWay(Prefs.WAY_HELPER);
                    updateNotification(Prefs.STATUS_WARN, "이 폰은 무선 디버깅 설정이 필요해요. 앱을 열어 주세요");
                    return;
                }
                updateNotification(Prefs.STATUS_WAIT, note);
                return;
            }
            updateNotification(Prefs.STATUS_WARN, "이어폰으로 보내지 못했어요. 이어폰을 다시 연결해 보세요");
            return;
        }
        verifyAndReport(r, uids, appNames, dev, () -> {
            direct.release();
            L.i("TESTRESULT reregister " + direct.apply(getApplicationContext(), uids, dev, Looper.getMainLooper()));
        }, note);
    }

    /** 권한 서버를 쓰는 설정인지 (켜져 있고, 무선 디버깅 방식이고, 처음 설정을 마침) */
    private boolean helperWanted() {
        return prefs.enabled() && prefs.way() == Prefs.WAY_HELPER && prefs.paired();
    }

    /**
     * USB 디버깅이 꺼지거나 켜졌을 때.
     * 꺼지면 권한 서버도 같이 꺼지는데, 이걸 차에 타서야 알면 그 운전에서는 고칠 방법이 없음
     * (오토보다 늦게 켠 권한 서버는 오토 규칙에 밀림). 그래서 그 자리에서 소리 나는 알림으로 알림.
     */
    private void onUsbDebuggingChanged(boolean on, boolean simulated) {
        if (on) {
            prefs.setKeepUsbDebugging(true);
            getSystemService(NotificationManager.class).cancel(ALERT_NID);
            L.i("TESTRESULT alert usb-on cleared");
            if (helperWanted()) {
                helperUp = false;
                schedule(1500); // 권한 서버 다시 켜기 (와이파이에 있으면 바로)
            }
        } else {
            boolean blocked = AdbActions.debuggingBlocked(this);
            // 자동 차단이 끈 건 사용자 뜻이 아니므로 '켜 두기'는 그대로 둠
            if (!simulated && !blocked) prefs.setKeepUsbDebugging(false);
            if (helperWanted()) {
                helperUp = false;
                showUsbOffAlert(blocked);
                schedule(1500);
            }
        }
        sendBroadcast(new Intent(STATUS_CHANGED).setPackage(getPackageName()));
    }

    private void showUsbOffAlert(boolean blocked) {
        String text = blocked
                ? "삼성 '보안 위험 자동 차단'이 켜져서 USB 디버깅이 꺼졌어요. 그래서 권한 서버도 멈췄어요. "
                        + "오토 연결 전에 자동 차단을 끄고 USB 디버깅을 다시 켜 주세요."
                : "USB 디버깅이 꺼져서 권한 서버도 멈췄어요. 직접 끈 게 아니라면 삼성 '보안 위험 자동 차단'이 켜진 거예요. "
                        + "오토 연결 전에 자동 차단을 끄고 USB 디버깅을 다시 켜 주세요.";
        PendingIntent open = PendingIntent.getActivity(this, 4,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent security = PendingIntent.getActivity(this, 5,
                new Intent(Settings.ACTION_SECURITY_SETTINGS), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent dev = PendingIntent.getActivity(this, 6,
                new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, ALERT_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_earphone)
                .setContentTitle("권한 서버가 꺼졌어요")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, "① 자동 차단 끄기", security).build())
                .addAction(new Notification.Action.Builder(null, "② USB 디버깅 켜기", dev).build())
                .build();
        getSystemService(NotificationManager.class).notify(ALERT_NID, n);
        L.i("TESTRESULT alert usboff shown blocked=" + blocked);
    }

    /** 권한 서버가 소리 없이 꺼진 경우도 잡음 (USB 디버깅이 켜져 있으면 다시 켜 보고, 꺼져 있으면 알림) */
    private final Runnable healthTask = new Runnable() {
        @Override
        public void run() {
            worker.postDelayed(this, HEALTH_MS);
            if (!helperWanted() || !helperUp) return;
            HelperClient hc = new HelperClient(prefs.helperToken(), prefs.helperPort());
            if (hc.ping() == HelperProtocol.VERSION) return;
            L.i("health: helper lost");
            helperUp = false;
            if (!AdbActions.usbDebuggingOn(RouterService.this)) {
                showUsbOffAlert(AdbActions.debuggingBlocked(RouterService.this));
            }
            schedule(100);
        }
    };

    /** 고른 앱의 실제 소리가 지금 이어폰 쪽으로 나가고 있는지 (권한 서버가 있을 때만 알 수 있음) */
    private boolean targetPlaying(int[] uids, AudioDeviceInfo dev) {
        if (!helperUp) return false;
        HelperClient hc = new HelperClient(prefs.helperToken(), prefs.helperPort());
        return HelperClient.targetPlayingOn(hc.players(), uids, dev.getType());
    }

    /**
     * 이어폰을 빼면 안드로이드가 음악을 멈추는 경우가 많음(버즈 착용 감지 포함).
     * 빼기 직전에 음악이 나오고 있었고 지금 소리가 차(오토)로 가는 상태면, 차에서 이어서 재생함.
     */
    private void maybeResumeInCar() {
        if (!prefs.resumeOnUnplug() || !prefs.enabled()) return;
        boolean recent = musicWasActive || System.currentTimeMillis() - musicStoppedAt < 8000;
        if (!recent) return;
        worker.postDelayed(() -> {
            if (am.isMusicActive()) return; // 멈추지 않고 이미 차로 이어서 나오는 중
            if (pickDevice() != null) return; // 그새 다시 꽂음
            int routed = com.feather.earphone.core.RouteProbe.probe();
            if (routed != AudioDeviceInfo.TYPE_REMOTE_SUBMIX) return; // 차(오토)로 가는 상태가 아니면 건드리지 않음
            long t = android.os.SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN,
                    android.view.KeyEvent.KEYCODE_MEDIA_PLAY, 0));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP,
                    android.view.KeyEvent.KEYCODE_MEDIA_PLAY, 0));
            L.i("TESTRESULT resumed in car after unplug");
        }, 1800);
    }

    /**
     * 우리 규칙이 실제로 이기는지 확인함. 안드로이드 오토가 우리보다 먼저 규칙을 등록했으면 오토가 이김.
     * 이때는 한 번만 다시 등록해 보고(이어폰을 다시 연결한 경우 대비), 그래도 안 되면 안내만 함.
     * 사용자에게 오토를 껐다 켜라고 하지 않음: 다음 시동 때 오토가 새로 연결되면 오토 규칙이 우리 뒤로 가서 저절로 맞춰짐.
     */
    private void verifyAndReport(PolicyRouter.Result r, int[] uids, String appNames, AudioDeviceInfo dev,
                                 Runnable reRegister, String note) {
        String suffix = note == null ? "" : "\n" + note + " (그동안은 기본 방식으로 동작해요)";
        if (uids.length == 0) {
            reRegistered = false;
            updateNotification(Prefs.STATUS_WARN, "이어폰으로 보낼 앱을 골라 주세요" + suffix);
            return;
        }
        if (dev == null) {
            reRegistered = false;
            updateNotification(Prefs.STATUS_IDLE, "이어폰을 연결하면 " + appNames + " 소리를 이어폰으로 보내요. 지금은 차(또는 폰)로 나와요" + suffix);
            return;
        }
        if (r.detail.startsWith("registered")) reRegistered = true; // 방금 새로 등록했으면 또 할 필요 없음
        int routed = com.feather.earphone.core.RouteProbe.probe();
        L.i("TESTRESULT verify routed=" + routed + " want=" + dev.getType());
        if (DevicePicker.sameKind(routed, dev.getType()) || targetPlaying(uids, dev)) {
            reRegistered = false;
            verifyUnknown = 0;
            updateNotification(Prefs.STATUS_OK, appNames + " → " + DevicePicker.label(dev) + suffix);
            return;
        }
        if (routed != AudioDeviceInfo.TYPE_REMOTE_SUBMIX) {
            // 측정용 소리가 아직 아무 데로도 안 나갔거나(막 연결된 블루투스 등) 알 수 없는 곳 → 오판하지 않고 잠시 뒤 다시 확인
            if (verifyUnknown++ < 3) {
                updateNotification(Prefs.STATUS_OK, appNames + " → " + DevicePicker.label(dev) + suffix);
                schedule(4000);
                return;
            }
            verifyUnknown = 0;
            updateNotification(Prefs.STATUS_WARN, DevicePicker.label(dev) + "으로 보내는지 확인하지 못했어요. "
                    + "이어폰을 다시 연결해 보세요" + suffix);
            return;
        }
        verifyUnknown = 0;
        if (!reRegistered) {
            reRegistered = true;
            reRegister.run();
            routed = com.feather.earphone.core.RouteProbe.probe();
            L.i("TESTRESULT verify-after-reregister routed=" + routed);
            if (DevicePicker.sameKind(routed, dev.getType())) {
                updateNotification(Prefs.STATUS_OK, appNames + " → " + DevicePicker.label(dev) + suffix);
                return;
            }
        }
        L.i("TESTRESULT verify=aa_first");
        if (note == null && prefs.way() == Prefs.WAY_HELPER && helperUp) {
            // 권한 서버가 이번 운전 중에 오토보다 늦게 켜진 경우. 다음 시동 때 오토가 새로 연결되면 저절로 맞춰짐
            updateNotification(Prefs.STATUS_WAIT, "권한 서버가 오토보다 늦게 켜져서 이번 운전에서는 차로 나와요. "
                    + "다음에 시동을 걸면 순서가 저절로 맞춰져서, 오토 연결 중에 꽂아도 바로 바뀌어요" + suffix);
        } else {
            updateNotification(Prefs.STATUS_WAIT, "오토가 먼저 연결돼 있어서 지금은 차로 나와요. 이 방식에서는 "
                    + DevicePicker.label(dev) + "을 시동 걸기 전에 꽂아 주세요. 무선 디버깅을 설정하면 순서와 "
                    + "상관없이 바뀌어요" + suffix);
        }
        schedule(10_000);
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
        AudioTrack t;
        try {
            // 이어폰을 막 뺀 순간처럼 규칙이 가리키는 출력이 잠깐 없으면 만들기 자체가 실패할 수 있음 → 앱이 죽지 않게
            t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.length * 2)
                    .build();
        } catch (Exception e) {
            L.w("tone create failed", e);
            return;
        }
        try {
            t.write(pcm, 0, pcm.length);
            t.play();
            Thread.sleep(400);
            AudioDeviceInfo routed = t.getRoutedDevice();
            L.i("TESTRESULT tone routed=" + (routed == null ? -1 : routed.getType()));
            Thread.sleep(600);
        } catch (Exception e) {
            L.w("tone failed", e);
        } finally {
            t.release();
        }
    }

    @Override
    public void onDestroy() {
        am.unregisterAudioDeviceCallback(deviceCallback);
        am.unregisterAudioPlaybackCallback(playbackCallback);
        worker.removeCallbacks(healthTask);
        getContentResolver().unregisterContentObserver(adbObserver);
        getContentResolver().unregisterContentObserver(usbObserver);
        try {
            getSystemService(ConnectivityManager.class).unregisterNetworkCallback(wifiCallback);
        } catch (Exception ignored) {
        }
        direct.release();
        workerThread.quitSafely();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
