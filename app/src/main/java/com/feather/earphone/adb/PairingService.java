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
        foreground(searching());
        if (ACTION_STOP.equals(action)) {
            finish(null);
            return START_NOT_STICKY;
        }
        if (ACTION_CODE.equals(action)) {
            Bundle r = RemoteInput.getResultsFromIntent(intent);
            CharSequence code = r == null ? null : r.getCharSequence(KEY_CODE);
            if (code != null && !busy) {
                busy = true;
                String c = code.toString().trim();
                new Thread(() -> pairAndLaunch(c), "pairing").start();
            }
            return START_NOT_STICKY;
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
                notifyNow(askCode());
            }
        });
        mdns.start();
    }

    private void pairAndLaunch(String code) {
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
            try {
                AdbManager.get(this).disconnect();
            } catch (Exception ignored) {
            }
            if (!res.startsWith("OK")) throw new IllegalStateException(res);
            new Prefs(this).setWay(Prefs.WAY_HELPER);
            RouterService.refresh(this);
            finish("준비 완료! 이제 재부팅해도 자동으로 켜져요.");
        } catch (Exception e) {
            L.w("pairing failed", e);
            busy = false;
            notifyNow(askCodeWithError("실패: " + e.getMessage() + " — 새 코드를 다시 입력해 주세요"));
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
            getSystemService(NotificationManager.class).notify(NID + 1, simple(message, true));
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

    private Notification searching() {
        return base().setContentText("무선 디버깅 → '페어링 코드로 기기 페어링'을 눌러 주세요")
                .setOngoing(true).build();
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
                .setOngoing(true).addAction(action).build();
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
