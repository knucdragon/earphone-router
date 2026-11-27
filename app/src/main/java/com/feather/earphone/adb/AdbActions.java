package com.feather.earphone.adb;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.provider.Settings;

import com.feather.earphone.core.HelperClient;
import com.feather.earphone.core.HelperProtocol;
import com.feather.earphone.core.L;
import com.feather.earphone.core.Prefs;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import io.github.muntashirakon.adb.AdbStream;

/**
 * 무선 디버깅으로 권한 서버를 띄우는 작업 모음. 모두 작업 스레드에서 부름.
 * 재부팅 뒤에는 와이파이 연결을 기다렸다가 무선 디버깅을 잠깐 켜서 서버를 띄우고 원래대로 끔.
 */
public final class AdbActions {
    private static final String ADB_WIFI = "adb_wifi_enabled";

    private AdbActions() {}

    public static boolean canWriteSecureSettings(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean developerOptionsOn(Context c) {
        return Settings.Global.getInt(c.getContentResolver(),
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1;
    }

    public static boolean wirelessDebuggingOn(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), ADB_WIFI, 0) == 1;
    }

    public static boolean wifiConnected(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        if (cm == null) return false;
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return true;
        }
        return false;
    }

    /** 페어링 코드로 짝을 맺음 */
    public static void pair(Context c, String host, int port, String code) throws Exception {
        AdbManager m = AdbManager.get(c);
        m.pair(host, port, code);
        new Prefs(c).setPaired(true);
        L.i("adb: paired");
    }

    /** 무선 디버깅에 접속. 접속돼 있으면 그대로 씀. */
    public static boolean connect(Context c) throws Exception {
        AdbManager m = AdbManager.get(c);
        if (m.isConnected()) return true;
        return m.connectTls(c, 15_000) || m.isConnected();
    }

    public static String exec(Context c, String cmd) throws Exception {
        AdbManager m = AdbManager.get(c);
        try (AdbStream s = m.openStream("shell:" + cmd)) {
            InputStream in = s.openInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            long until = System.currentTimeMillis() + 15_000;
            while (System.currentTimeMillis() < until && (n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString(StandardCharsets.UTF_8.name()).trim();
        }
    }

    /**
     * 셸 권한으로 권한 서버를 띄움. 같은 포트에 옛 서버가 있으면 먼저 끔.
     * WRITE_SECURE_SETTINGS도 이때 앱에 부여해 둠(다음 재부팅 때 무선 디버깅을 스스로 켜려고).
     */
    public static String launchHelper(Context c) throws Exception {
        Prefs p = new Prefs(c);
        HelperClient client = new HelperClient(p.helperToken(), p.helperPort());
        if (client.ping() >= 0) client.stop();
        String pkg = c.getPackageName();
        StringBuilder out = new StringBuilder();
        out.append(exec(c, "pm grant " + pkg + " android.permission.WRITE_SECURE_SETTINGS 2>&1")).append('\n');
        String apk = c.getApplicationInfo().sourceDir;
        String cmd = "S=''; command -v setsid >/dev/null 2>&1 && S=setsid; "
                + "CLASSPATH='" + apk + "' $S nohup app_process /system/bin --nice-name=feather_earphone "
                + "com.feather.earphone.shell.RouterServer " + p.helperToken() + " " + p.helperPort()
                + " </dev/null >/dev/null 2>&1 & echo started";
        out.append(exec(c, cmd));
        for (int i = 0; i < 20; i++) {
            if (client.ping() == HelperProtocol.VERSION) {
                L.i("adb: helper up");
                return "OK " + out;
            }
            Thread.sleep(300);
        }
        return "FAIL helper not responding " + out;
    }

    /**
     * 권한 서버가 없으면 띄움. 재부팅 뒤 자동 시작에 씀.
     *
     * @param waitWifi true면 와이파이가 연결될 때까지 기다림
     */
    public static String ensureHelper(Context c, boolean waitWifi, Runnable onWaitingWifi) {
        Prefs p = new Prefs(c);
        HelperClient client = new HelperClient(p.helperToken(), p.helperPort());
        int v = client.ping();
        if (v == HelperProtocol.VERSION) return "OK running";
        if (!p.paired()) return "FAIL not paired";
        boolean notified = false;
        while (!wifiConnected(c)) {
            if (!waitWifi) return "FAIL no wifi";
            if (!notified && onWaitingWifi != null) {
                onWaitingWifi.run();
                notified = true;
            }
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                return "FAIL interrupted";
            }
        }
        boolean turnedOn = false;
        try {
            if (!wirelessDebuggingOn(c)) {
                if (!canWriteSecureSettings(c)) return "FAIL wireless debugging off";
                Settings.Global.putInt(c.getContentResolver(), ADB_WIFI, 1);
                turnedOn = true;
                Thread.sleep(2500);
            }
            boolean ok = false;
            Exception last = null;
            for (int i = 0; i < 3 && !ok; i++) {
                try {
                    ok = connect(c);
                } catch (Exception e) {
                    last = e;
                    Thread.sleep(2000);
                }
            }
            if (!ok) return "FAIL connect " + (last == null ? "" : last.getMessage());
            return launchHelper(c);
        } catch (Exception e) {
            L.w("ensureHelper failed", e);
            return "FAIL " + e.getMessage();
        } finally {
            try {
                AdbManager.get(c).disconnect();
            } catch (Exception ignored) {
            }
            if (turnedOn && canWriteSecureSettings(c)) {
                // 서버는 무선 디버깅을 꺼도 계속 돌아감. 배터리·보안을 위해 원래대로 끔.
                try {
                    Settings.Global.putInt(c.getContentResolver(), ADB_WIFI, 0);
                } catch (Exception ignored) {
                }
            }
        }
    }
}
