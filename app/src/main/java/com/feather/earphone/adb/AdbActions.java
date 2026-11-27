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

    /** USB 디버깅. 이게 켜져 있어야 무선 디버깅을 꺼도(와이파이를 벗어나도) adbd와 권한 서버가 살아 있음 */
    public static boolean usbDebuggingOn(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1;
    }

    public static boolean setUsbDebugging(Context c, boolean on) {
        try {
            lastSelfToggle = System.currentTimeMillis();
            Settings.Global.putInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, on ? 1 : 0);
            return true;
        } catch (SecurityException e) {
            L.w("adb: cannot toggle usb debugging", e);
            return false;
        }
    }

    public static boolean wifiConnected(Context c) {
        return wifiNetwork(c, false) != null;
    }

    /**
     * 지금 연결된 와이파이. validatedOnly면 인터넷이 되는 와이파이만 (차량 무선 오토용 와이파이처럼
     * 인터넷이 없는 망에서 무선 디버깅을 켜면 '이 네트워크에서 허용할까요?' 창이 떠서 피함).
     */
    public static Network wifiNetwork(Context c, boolean validatedOnly) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        if (cm == null) return null;
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc == null || !nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
            if (validatedOnly && !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) continue;
            return n;
        }
        return null;
    }

    /** 앱이 스스로 무선 디버깅을 켜고 끈 마지막 시각 (설정 변경 감지에서 앱 자신의 변경은 무시하려고) */
    public static volatile long lastSelfToggle;

    private static boolean setWirelessDebugging(Context c, boolean on) {
        try {
            lastSelfToggle = System.currentTimeMillis();
            Settings.Global.putInt(c.getContentResolver(), ADB_WIFI, on ? 1 : 0);
            return true;
        } catch (SecurityException e) {
            // 안드로이드 17 일부 버전부터는 앱이 무선 디버깅을 스스로 못 켬
            L.w("adb: cannot toggle wireless debugging", e);
            return false;
        }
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
     * 무선 디버깅을 끄면 adbd가 멈추면서 자식 프로세스를 함께 정리하므로, 서버는 adbd 묶음(cgroup)에서 빠져나와 실행함.
     */
    public static String launchHelper(Context c) throws Exception {
        Prefs p = new Prefs(c);
        HelperClient client = new HelperClient(p.helperToken(), p.helperPort());
        if (client.ping() >= 0) {
            client.stop();
            Thread.sleep(500);
        }
        String pkg = c.getPackageName();
        StringBuilder out = new StringBuilder();
        out.append(exec(c, "pm grant " + pkg + " android.permission.WRITE_SECURE_SETTINGS 2>&1")).append('\n');
        String apk = c.getApplicationInfo().sourceDir;
        String inner = "for f in /acct/cgroup.procs /sys/fs/cgroup/cgroup.procs /dev/cg2_bpf/cgroup.procs; do "
                + "[ -w $f ] && echo $$ > $f; done 2>/dev/null; "
                + "exec app_process /system/bin --nice-name=feather_earphone com.feather.earphone.shell.RouterServer "
                + p.helperToken() + " " + p.helperPort();
        String cmd = "S=''; command -v setsid >/dev/null 2>&1 && S=setsid; "
                + "CLASSPATH='" + apk + "' $S nohup sh -c '" + inner + "' </dev/null >/dev/null 2>&1 & echo started";
        out.append(exec(c, cmd));
        for (int i = 0; i < 25; i++) {
            if (client.ping() == HelperProtocol.VERSION) {
                L.i("adb: helper up");
                return "OK " + out.toString().replace('\n', ' ');
            }
            Thread.sleep(300);
        }
        return "FAIL helper not responding " + out.toString().replace('\n', ' ');
    }

    /**
     * 권한 서버가 없으면 띄움 (기다리지 않음).
     *
     * @param manual 사용자가 직접 누른 경우 true (인터넷 안 되는 와이파이에서도 시도)
     * @return "OK …" 또는 "FAIL no wifi" / "FAIL wireless debugging off" / "FAIL untrusted network" / "FAIL …"
     */
    public static String ensureHelper(Context c, boolean manual) {
        Prefs p = new Prefs(c);
        HelperClient client = new HelperClient(p.helperToken(), p.helperPort());
        if (client.ping() == HelperProtocol.VERSION) return "OK running";
        if (!p.paired()) return "FAIL not paired";
        if (wifiNetwork(c, !manual) == null) return "FAIL no wifi";
        boolean turnedOn = false;
        boolean leaveOn = false;
        try {
            if (!wirelessDebuggingOn(c)) {
                if (!canWriteSecureSettings(c) || !setWirelessDebugging(c, true)) {
                    return "FAIL wireless debugging off";
                }
                turnedOn = true;
                Thread.sleep(2500);
                if (!wirelessDebuggingOn(c)) {
                    // 시스템이 바로 다시 끔 = 이 와이파이를 '항상 허용'하지 않았음 (화면에 허용 창이 뜸)
                    turnedOn = false;
                    return "FAIL untrusted network";
                }
            }
            String r = connectAndLaunch(c);
            if (!r.startsWith("OK")) return r;
            String settled = settle(c);
            leaveOn = settled.contains("kept");
            turnedOn = false; // settle()가 알아서 정리함
            return "OK " + settled;
        } catch (Exception e) {
            L.w("ensureHelper failed", e);
            return "FAIL " + e.getMessage();
        } finally {
            disconnectQuietly(c);
            if (turnedOn && !leaveOn && canWriteSecureSettings(c)) setWirelessDebugging(c, false);
        }
    }

    private static String connectAndLaunch(Context c) throws Exception {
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
    }

    private static void disconnectQuietly(Context c) {
        try {
            AdbManager.get(c).disconnect();
        } catch (Exception ignored) {
        }
    }

    /**
     * 권한 서버를 띄운 뒤 정리함.
     * - 안드로이드는 무선 디버깅과 USB 디버깅이 둘 다 꺼지면 adbd를 멈추면서 adbd가 띄운 프로세스를 모두 끔.
     *   그래서 USB 디버깅은 켜 둠(사용자가 직접 끈 경우는 존중). 그래야 와이파이를 벗어나도(차 안) 서버가 살아 있음.
     * - 무선 디버깅은 다시 끔(배터리·보안). 그래도 서버가 꺼지는 폰이면 무선 디버깅을 켜 둔 채로 둠.
     * - 7일 동안 안 쓰면 페어링이 풀리는 기능을 끔(재부팅이 드문 폰에서 다시 페어링하지 않게).
     *
     * @return "off" (무선 디버깅 끔, 서버 유지) / "kept" (켜 둠) / "skip" (권한 없음)
     */
    public static String settle(Context c) throws Exception {
        Prefs p = new Prefs(c);
        if (!canWriteSecureSettings(c)) return "skip";
        try {
            Settings.Global.putLong(c.getContentResolver(), "adb_allowed_connection_time", 0L);
        } catch (Exception e) {
            L.w("adb: cannot disable authorization timeout", e);
        }
        if (!usbDebuggingOn(c) && p.keepUsbDebugging()) {
            setUsbDebugging(c, true);
            Thread.sleep(1500);
        }
        if (!wirelessDebuggingOn(c)) return "off";
        if (p.keepAdbOn()) return "kept";
        disconnectQuietly(c);
        if (!setWirelessDebugging(c, false)) return "skip";
        Thread.sleep(3500);
        HelperClient client = new HelperClient(p.helperToken(), p.helperPort());
        if (client.ping() == HelperProtocol.VERSION) {
            L.i("adb: wireless debugging off, helper still running");
            return "off";
        }
        L.i("adb: helper stopped with wireless debugging, keeping it on");
        if (usbDebuggingOn(c)) p.setKeepAdbOn(true); // USB 디버깅이 켜져 있는데도 꺼지는 폰
        setWirelessDebugging(c, true);
        Thread.sleep(2500);
        String r = connectAndLaunch(c);
        disconnectQuietly(c);
        return r.startsWith("OK") ? "kept" : "kept " + r;
    }
}
