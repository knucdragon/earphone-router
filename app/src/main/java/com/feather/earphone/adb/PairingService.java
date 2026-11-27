package com.feather.earphone.adb;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;

import com.feather.earphone.MainActivity;
import com.feather.earphone.R;
import com.feather.earphone.RouterService;
import com.feather.earphone.SetupActivity;
import com.feather.earphone.core.L;
import com.feather.earphone.core.Prefs;

import io.github.muntashirakon.adb.android.AdbMdns;

/**
 * 무선 디버깅 페어링 도우미.
 * 설정 화면의 '페어링 코드로 기기 페어링' 창을 띄워 둔 채로 알림창에서 코드를 입력하게 함.
 */
public class PairingService extends Service {
    public static final String ACTION_START = "com.feather.earphone.PAIR_START";
    public static final String ACTION_CODE = "com.feather.earphone.PAIR_CODE";
    public static final String ACTION_STOP = "com.feather.earphone.PAIR_STOP";
    public static final String DONE = "com.feather.earphone.PAIR_DONE";
    private static final String KEY_CODE = "code";
    private static final String CHANNEL = "pairing";
    private static final int NID = 21;

    /** 설정 화면에 보여 줄 지금 단계 (null이면 시작 전) */
    public static volatile String state;

    private AdbMdns mdns;
    private volatile String host = "127.0.0.1";
    private volatile int port = -1;
    private volatile boolean busy;

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationChannel ch = new NotificationChannel(CHANNEL, "무선 디버깅 페어링",
                NotificationManager.IMPORTANCE_HIGH);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            state = null;
            finish(null);
            return START_NOT_STICKY;
        }
        if (ACTION_CODE.equals(action)) {
            foreground(simple("페어링하는 중…", false));
            Bundle r = RemoteInput.getResultsFromIntent(intent);
            CharSequence code = r == null ? null : r.getCharSequence(KEY_CODE);
            if (code != null && !busy) {
                busy = true;
                String c = code.toString().trim();
                new Thread(() -> pairAndLaunch(c), "pairing").start();
            } else if (!busy) {
                notifyNow(askCode());
            }
            return START_NOT_STICKY;
        }
        foreground(searching());
        if (state == null || state.startsWith("실패") || state.equals("완료")) {
            state = "'페어링 코드로 기기 페어링' 창을 기다리는 중";
        }
        startDiscovery();
        return START_NOT_STICKY;
    }

    private void startDiscovery() {
        if (mdns != null) return;
        mdns = new AdbMdns(this, AdbMdns.SERVICE_TYPE_TLS_PAIRING, (addr, p) -> {
            if (p > 0) {
                port = p;
                if (addr != null) host = addr.getHostAddress();
                L.i("pairing: found port " + p);
                if (!busy) {
                    state = "코드 입력 준비됨 — 알림창의 '코드 입력'에 6자리를 넣어 주세요";
                    notifyNow(askCode());
                }
            }
        });
        mdns.start();
    }

    private void pairAndLaunch(String code) {
        state = "페어링하는 중…";
        notifyNow(simple("페어링하는 중…", false));
        try {
            Exception last = null;
            boolean paired = false;
            for (String h : new String[]{"127.0.0.1", host}) {
                try {
                    AdbActions.pair(this, h, port, code);
                    paired = true;
                    break;
                } catch (Exception e) {
                    last = e;
                }
            }
            if (!paired) throw last != null ? last : new IllegalStateException("pair failed");
            state = "페어링 완료. 권한 서버를 켜는 중…";
            notifyNow(simple("페어링 완료. 권한 서버를 켜는 중…", false));
            boolean connected = false;
            for (int i = 0; i < 5 && !connected; i++) {
                try {
                    connected = AdbActions.connect(this);
                } catch (Exception e) {
                    last = e;
                    Thread.sleep(1500);
                }
            }
            if (!connected) throw last != null ? last : new IllegalStateException("connect failed");
            String res = AdbActions.launchHelper(this);
            if (!res.startsWith("OK")) throw new IllegalStateException(res);
            // 무선 디버깅은 다시 꺼 둠 (서버는 계속 돌아감). 이 폰이 같이 끄면 켜 둔 채로 둠
            String settled = AdbActions.settle(this);
            try {
                AdbManager.get(this).disconnect();
            } catch (Exception ignored) {
            }
            new Prefs(this).setWay(Prefs.WAY_HELPER);
            RouterService.refresh(this);
            state = "완료";
            finish(settled.startsWith("off")
                    ? "설정 완료! 무선 디버깅은 다시 꺼 뒀어요. 재부팅해도 와이파이에 연결되면 알아서 켜져요."
                    : "설정 완료! 이 폰은 무선 디버깅을 켜 둬야 해서 켜 둔 채로 뒀어요. 와이파이를 벗어나면 "
                            + "권한 서버가 꺼질 수 있어요.");
        } catch (Exception e) {
            L.w("pairing failed", e);
            busy = false;
            boolean paired = new Prefs(this).paired();
            String why = paired ? "권한 서버를 켜지 못했어요. 앱의 '권한 서버 켜기'를 눌러 주세요"
                    : "코드가 틀렸거나 시간이 지났어요. 새 코드를 다시 입력해 주세요";
            state = "실패: " + why;
            if (paired) {
                finish(why);
            } else {
                notifyNow(askCodeWithError(why));
            }
        }
    }

    private void finish(String message) {
        if (mdns != null) {
            mdns.stop();
            mdns = null;
        }
        sendBroadcast(new Intent(DONE).setPackage(getPackageName()));
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (message != null) {
            PendingIntent openMain = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class),
                    PendingIntent.FLAG_IMMUTABLE);
            getSystemService(NotificationManager.class).notify(NID + 1,
                    base().setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message))
                            .setContentIntent(openMain).setAutoCancel(true).build());
        }
        stopSelf();
    }

    private void foreground(Notification n) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NID, n);
        }
    }

    private void notifyNow(Notification n) {
        getSystemService(NotificationManager.class).notify(NID, n);
    }

    private Notification.Builder base() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, SetupActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_earphone)
                .setContentTitle("깃털 이어폰 · 무선 디버깅 연결")
                .setContentIntent(open);
    }

    private Notification.Action stopAction() {
        PendingIntent stop = PendingIntent.getService(this, 8,
                new Intent(this, PairingService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(null, "그만하기", stop).build();
    }

    private Notification searching() {
        String t = "개발자 옵션 → 무선 디버깅 → '페어링 코드로 기기 페어링'을 눌러 주세요";
        return base().setContentText(t).setStyle(new Notification.BigTextStyle().bigText(t))
                .setOngoing(true).addAction(stopAction()).build();
    }

    private Notification simple(String text, boolean autoCancel) {
        return base().setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setOngoing(!autoCancel).setAutoCancel(autoCancel).build();
    }

    private Notification askCode() {
        return askCodeWithError("화면에 보이는 6자리 코드를 여기에 입력하세요");
    }

    private Notification askCodeWithError(String text) {
        RemoteInput input = new RemoteInput.Builder(KEY_CODE).setLabel("페어링 코드 6자리").build();
        PendingIntent pi = PendingIntent.getService(this, 7,
                new Intent(this, PairingService.class).setAction(ACTION_CODE),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        Notification.Action action = new Notification.Action.Builder(null, "코드 입력", pi)
                .addRemoteInput(input).build();
        return base().setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setOngoing(true).addAction(action).addAction(stopAction()).build();
    }

    @Override
    public void onDestroy() {
        if (mdns != null) mdns.stop();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
