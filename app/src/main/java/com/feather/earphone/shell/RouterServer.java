package com.feather.earphone.shell;

import android.media.AudioDeviceInfo;
import android.os.Handler;
import android.os.Looper;

import com.feather.earphone.core.DevicePicker;
import com.feather.earphone.core.HelperProtocol;
import com.feather.earphone.core.L;
import com.feather.earphone.core.PolicyRouter;
import com.feather.earphone.core.SlotRouter;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * 권한 서버. 무선 디버깅(셸 권한)으로 아래처럼 실행됨.
 * <pre>CLASSPATH=&lt;apk&gt; app_process /system/bin com.feather.earphone.shell.RouterServer &lt;token&gt; &lt;port&gt;</pre>
 * 셸 권한(MODIFY_AUDIO_ROUTING)으로 오디오 정책을 등록하고, 이어폰 연결 상태를 2초마다 확인해 다시 적용함.
 */
public final class RouterServer {
    /** 대기 규칙이 없는 이어폰 종류에 쓰는 기존 방식(연결될 때 등록) */
    private static final PolicyRouter ROUTER = new PolicyRouter();
    private static final SlotRouter SLOTS = new SlotRouter();
    /** 자동 테스트: 폰 스피커를 '이어폰'으로 보고 SIM 명령으로 연결·분리를 흉내 냄 */
    private static boolean testMode;
    private static volatile boolean simConnected;
    private static Handler main;
    private static volatile int mode = DevicePicker.MODE_AUTO;
    private static volatile Set<String> excluded = new HashSet<>();
    private static volatile int[] uids = new int[0];
    private static volatile String lastResult = "idle";

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("usage: RouterServer <token> <port>");
            System.exit(2);
        }
        final String token = args[0];
        final int port = Integer.parseInt(args[1]);
        testMode = args.length > 2 && args[2].equals("test");
        say("main start uid=" + android.os.Process.myUid() + " sdk=" + android.os.Build.VERSION.SDK_INT);
        // 실행한 셸·adbd와 묶이지 않게 새 세션으로 (setsid 명령이 없던 폰 대비. 이미 됐으면 오류는 무시)
        try {
            android.system.Os.setsid();
            say("helper: setsid ok");
        } catch (Throwable e) {
            say("helper: setsid skipped (" + e.getMessage() + ")");
        }
        Looper.prepareMainLooper();
        main = new Handler(Looper.getMainLooper());

        final ServerSocket server;
        try {
            server = new ServerSocket(port, 4, InetAddress.getByName("127.0.0.1"));
        } catch (Exception e) {
            L.w("helper: port busy, another helper may be running", e);
            System.exit(3);
            return;
        }
        say("helper: started uid=" + android.os.Process.myUid() + " port=" + port
                + " version=" + HelperProtocol.VERSION + (testMode ? " test" : ""));
        // 앱이 바로 확인할 수 있게 접속 받기부터 시작함 (대기 규칙 등록이 늦어도 응답은 됨)
        Thread t = new Thread(() -> {
            while (true) {
                try (Socket s = server.accept()) {
                    s.setSoTimeout(10000);
                    handle(s, token);
                } catch (Throwable e) {
                    L.w("helper: client error", e);
                }
            }
        }, "helper-accept");
        t.setDaemon(true);
        t.start();

        // 대기 규칙은 되도록 일찍(오토보다 먼저) 등록해 둠
        try {
            if (testMode) {
                SLOTS.init(new int[]{AudioDeviceInfo.TYPE_BUILTIN_SPEAKER}, new HashSet<>());
            } else {
                Set<Integer> present = new HashSet<>();
                for (AudioDeviceInfo d : PolicyRouter.outputDevicesStatic()) present.add(d.getType());
                SLOTS.init(SlotRouter.earphoneTypes(), present);
                for (int type : SlotRouter.earphoneTypes()) if (!present.contains(type)) TRIED.add(type);
            }
        } catch (Throwable e) {
            L.w("helper: slot init failed", e);
            e.printStackTrace();
        }
        say("helper: slots=" + SLOTS.capability());

        main.post(RouterServer::tick);
        say("helper: ready");
        Looper.loop();
    }

    /**
     * 시스템(오디오 정책)에 등록된 소리 규칙을 등록 순서대로 요약함. 앞에 있는 규칙이 이김.
     * 오토(LOOP_BACK) 규칙이 우리 대기 규칙(RENDER, 주소 없음)보다 앞이면 '오토가 먼저' 상태.
     */
    static String mixSummary() {
        StringBuilder b = new StringBuilder();
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"dumpsys", "media.audio_policy"});
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            parseMixes(r, b);
            p.destroy();
        } catch (Throwable e) {
            b.append("dumpsys failed: ").append(e).append('\n');
        }
        if (b.length() == 0) b.append("(no mixes found)\n");
        return b.toString();
    }

    /** dumpsys media.audio_policy 출력에서 소리 규칙 구역만 요약 (시험하기 쉽게 따로 뺌) */
    static void parseMixes(java.io.BufferedReader r, StringBuilder b) throws java.io.IOException {
        {
            String line;
            String cur = null;
            boolean done = false;
            StringBuilder raw = new StringBuilder();
            // 예) "Audio Policy Mix 1 (0x7b…):" 또는 "- Mix 1:" 로 규칙 하나가 시작함
            java.util.regex.Pattern start = java.util.regex.Pattern.compile(
                    "(?i)^(-\\s*)?(audio policy )?mix (\\d+)\\b.*");
            while (!done && (line = r.readLine()) != null) {
                String t = line.trim();
                java.util.regex.Matcher m = start.matcher(t);
                if (m.matches() && !t.toLowerCase(java.util.Locale.ROOT).startsWith("- mix type")) {
                    if (cur != null) b.append(cur).append('\n');
                    cur = "Mix " + m.group(3);
                    if (raw.length() < 3000) raw.append(t).append('\n');
                    continue;
                }
                if (cur == null) continue;
                if (raw.length() < 3000) raw.append(t).append('\n');
                if (t.isEmpty()) continue;
                if (!t.startsWith("-")) {
                    // 소리 규칙 구역이 끝남
                    b.append(cur).append('\n');
                    cur = null;
                    done = true;
                    break;
                }
                String v = t.replaceFirst("^-\\s*", "");
                if (v.startsWith("Route Flags")) cur += " | " + v.replace("Route Flags:", "flags=").replace("= ", "=");
                else if (v.startsWith("device type")) cur += " | " + v.replace("device type:", "dev=").replace("= ", "=")
                        .replace("AUDIO_DEVICE_OUT_", "");
                else if (v.startsWith("device address")) cur += " | " + v.replace("device address:", "addr=")
                        .replace("= ", "=");
                else if (v.startsWith("Criterion")) cur += " | " + v;
                if (cur.length() > 600) cur = cur.substring(0, 600);
                if (b.length() > 6000) break;
            }
            if (cur != null) b.append(cur).append('\n');
            if (b.length() == 0 && raw.length() > 0) b.append("(raw)\n").append(raw);
        }
    }

    /**
     * 지금 재생 중인 소리들이 실제로 어느 기기로 나가는지: "uid:용도:상태:기기종류" 를 공백으로 이음.
     * 상태 2 = 재생 중. (측정용 소리 대신 실제 앱 소리로 확인하려고)
     */
    static String players() {
        StringBuilder b = new StringBuilder();
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            android.os.IBinder bind = (android.os.IBinder) sm.getMethod("getService", String.class).invoke(null, "audio");
            Object svc = Class.forName("android.media.IAudioService$Stub")
                    .getMethod("asInterface", android.os.IBinder.class).invoke(null, bind);
            java.util.List<?> confs = (java.util.List<?>) svc.getClass().getMethod("getActivePlaybackConfigurations")
                    .invoke(svc);
            for (Object c : confs) {
                Class<?> k = c.getClass();
                int uid = (Integer) k.getMethod("getClientUid").invoke(c);
                int st = (Integer) k.getMethod("getPlayerState").invoke(c);
                android.media.AudioAttributes a = (android.media.AudioAttributes) k.getMethod("getAudioAttributes")
                        .invoke(c);
                int dev = -1;
                try {
                    Object d = k.getMethod("getAudioDeviceInfo").invoke(c);
                    if (d != null) dev = ((AudioDeviceInfo) d).getType();
                } catch (Throwable ignored) {
                    // 기기 정보가 없는 버전
                }
                b.append(uid).append(':').append(a.getUsage()).append(':').append(st).append(':').append(dev)
                        .append(' ');
            }
        } catch (Throwable e) {
            b.append("err ").append(e.getClass().getSimpleName());
        }
        return b.toString().trim();
    }

    /** 로그와 시작 기록 파일(표준 출력) 양쪽에 남김 */
    private static void say(String m) {
        L.i(m);
        System.out.println(m);
        System.out.flush();
    }

    private static void handle(Socket s, String token) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        OutputStream out = s.getOutputStream();
        String first = in.readLine();
        if (first == null || !first.equals("AUTH " + token)) {
            write(out, "DENIED");
            return;
        }
        write(out, "OK");
        String line;
        while ((line = in.readLine()) != null) {
            line = line.trim();
            if (line.equals("PING")) {
                write(out, "PONG " + HelperProtocol.VERSION + " " + (ROUTER.isActive() ? 1 : 0) + " " + lastResult
                        + " fakeaa=" + FakeAuto.state()
                        + " slots=" + (SLOTS.capability().isEmpty() ? "-" : SLOTS.capability()));
            } else if (line.startsWith("SET ")) {
                String[] p = line.split(" ");
                if (p.length < 4) {
                    write(out, "FAIL bad SET");
                    continue;
                }
                mode = Integer.parseInt(p[1]);
                Set<String> ex = new HashSet<>();
                if (!p[2].equals("-")) for (String a : p[2].split(",")) if (!a.isEmpty()) ex.add(a);
                excluded = ex;
                int[] u = new int[0];
                if (!p[3].equals("-")) {
                    String[] parts = p[3].split(",");
                    u = new int[parts.length];
                    for (int i = 0; i < parts.length; i++) u[i] = Integer.parseInt(parts[i]);
                }
                uids = u;
                // 메인 스레드에서 적용하고 결과를 기다림
                final Object lock = new Object();
                final String[] result = new String[1];
                main.post(() -> {
                    String r = applyNow();
                    synchronized (lock) {
                        result[0] = r;
                        lock.notifyAll();
                    }
                });
                synchronized (lock) {
                    long until = System.currentTimeMillis() + 5000;
                    while (result[0] == null && System.currentTimeMillis() < until) {
                        lock.wait(500);
                    }
                }
                write(out, result[0] == null ? "FAIL timeout" : result[0]);
            } else if (line.equals("REAPPLY")) {
                final Object lock = new Object();
                final String[] result = new String[1];
                main.post(() -> {
                    ROUTER.release();
                    String r = applyNow();
                    synchronized (lock) {
                        result[0] = r;
                        lock.notifyAll();
                    }
                });
                synchronized (lock) {
                    long until = System.currentTimeMillis() + 5000;
                    while (result[0] == null && System.currentTimeMillis() < until) {
                        lock.wait(500);
                    }
                }
                write(out, result[0] == null ? "FAIL timeout" : result[0]);
            } else if (line.startsWith("SIM ")) {
                simConnected = line.endsWith("1");
                L.i("helper: sim connected=" + simConnected);
                main.post(RouterServer::applyNow);
                write(out, "OK sim " + simConnected);
            } else if (line.startsWith("FAKEAA ")) {
                // 점검용 오토 흉내 켜기(연장 포함)/끄기. 켤 때는 가로채기가 실제로 켜질 때까지 기다림
                final boolean on = line.endsWith("1");
                final Object lock = new Object();
                final String[] result = new String[1];
                main.post(() -> {
                    String r = on ? FakeAuto.start() : FakeAuto.stop();
                    synchronized (lock) {
                        result[0] = r;
                        lock.notifyAll();
                    }
                });
                synchronized (lock) {
                    long until = System.currentTimeMillis() + 5000;
                    while (result[0] == null && System.currentTimeMillis() < until) lock.wait(500);
                }
                String r = result[0] == null ? "FAIL timeout" : result[0];
                if (on && r.startsWith("OK")) {
                    long until = System.currentTimeMillis() + 12_000;
                    while (FakeAuto.state().equals("starting") && System.currentTimeMillis() < until) Thread.sleep(200);
                    r = FakeAuto.state().equals("on") ? "OK on" : "FAIL " + FakeAuto.state();
                }
                write(out, r);
            } else if (line.equals("PLAYERS")) {
                write(out, players());
            } else if (line.equals("DIAG")) {
                // 원인 기록: 서버 상태 + 출력 기기 + 시스템에 등록된 소리 규칙 순서 + 최근 기록 (한 줄로 보냄)
                StringBuilder b = new StringBuilder();
                b.append("[helper] v").append(HelperProtocol.VERSION).append(" last=").append(lastResult)
                        .append(" slots=").append(SLOTS.capability()).append(" fakeaa=").append(FakeAuto.state())
                        .append(" mode=").append(mode).append(" uids=").append(java.util.Arrays.toString(uids))
                        .append(" excluded=").append(excluded).append(" activeMedia=").append(activeMediaType())
                        .append('\n');
                b.append("[outputs]");
                for (AudioDeviceInfo d : PolicyRouter.outputDevicesStatic()) {
                    b.append(' ').append(d.getType()).append(':').append(d.getProductName());
                }
                b.append('\n').append("[players] ").append(players());
                b.append('\n').append("[mixes]\n").append(mixSummary()).append("[log]\n").append(L.recent());
                write(out, b.toString().replace("\r", "").replace("\n", "\\n"));
            } else if (line.equals("STOP")) {
                main.post(() -> {
                    FakeAuto.stop();
                    ROUTER.release();
                    SLOTS.release();
                    L.i("helper: stopped by app");
                    System.exit(0);
                });
                write(out, "BYE");
                return;
            } else {
                write(out, "FAIL unknown");
            }
        }
    }

    private static void write(OutputStream out, String s) throws Exception {
        out.write((s + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static String applyNow() {
        AudioDeviceInfo[] outs = PolicyRouter.outputDevicesStatic();
        AudioDeviceInfo dev;
        if (testMode && mode == DevicePicker.MODE_SPEAKER_TEST) {
            dev = simConnected ? DevicePicker.pick(outs, mode, excluded) : null;
        } else {
            dev = DevicePicker.pick(outs, mode, excluded);
            if (dev != null && DevicePicker.isBluetooth(dev.getType())) dev = preferActiveBt(outs, dev);
        }
        // 대기 규칙은 '기기 종류' 단위라서, 같은 종류 블루투스 기기가 둘 이상 연결돼 있을 때만
        // 어느 기기인지 못 가림 → 그때만 그 기기를 콕 집어 등록함.
        // (예전엔 종류가 달라도(차량 A2DP + 이어폰 LE 오디오 등) 둘이면 대기 규칙을 안 써서 오토에 밀렸음)
        int sameType = 0;
        if (dev != null) for (AudioDeviceInfo d : outs) if (d.getType() == dev.getType()) sameType++;
        Integer slotType = dev == null ? null
                : (DevicePicker.isBluetooth(dev.getType()) && sameType > 1 ? null : dev.getType());
        boolean viaSlot = SLOTS.route(slotType, uids);
        PolicyRouter.Result r = viaSlot
                ? ROUTER.apply(null, new int[0], null, Looper.getMainLooper())
                : ROUTER.apply(null, uids, dev, Looper.getMainLooper());
        String how = viaSlot ? "slot type=" + slotType : r.detail;
        String res = (r.ok ? "OK " : "FAIL ") + DevicePicker.label(dev).replace(' ', '_') + " " + how.replace(' ', '_');
        if (!how.startsWith("unchanged") && !how.equals(lastHow)) {
            L.i("helper: apply " + (r.ok ? "OK " : "FAIL ") + how + " device=" + DevicePicker.label(dev));
            lastHow = how;
        }
        lastResult = res.replace(' ', '|');
        return res;
    }

    private static String lastHow = "";
    private static int lastActiveBt = -2;

    /**
     * 같은 이어폰이 블루투스 일반(A2DP)·LE 오디오 둘 다로 잡히면, 폰이 지금 실제로 미디어에 쓰는 쪽을 고름.
     * 오토가 가로채지 않는 미디어 용도(USAGE_UNKNOWN)를 시스템이 어디로 보내는지 물어봄.
     */
    private static AudioDeviceInfo preferActiveBt(AudioDeviceInfo[] outs, AudioDeviceInfo dev) {
        java.util.List<AudioDeviceInfo> same = new java.util.ArrayList<>();
        for (AudioDeviceInfo d : outs) {
            if (DevicePicker.isBluetooth(d.getType())
                    && String.valueOf(d.getProductName()).equals(String.valueOf(dev.getProductName()))) same.add(d);
        }
        if (same.size() < 2) return dev;
        int active = activeMediaType();
        if (active != lastActiveBt) {
            L.i("helper: bluetooth types=" + same.size() + " active media type=" + active);
            lastActiveBt = active;
        }
        for (AudioDeviceInfo d : same) if (d.getType() == active) return d;
        return dev;
    }

    /** 시스템이 일반 미디어 소리를 보낼 기기 종류 (모르면 -1) */
    static int activeMediaType() {
        try {
            android.media.AudioAttributes attr = new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_UNKNOWN).build();
            Class<?> as = Class.forName("android.media.AudioSystem");
            Object list;
            try {
                list = as.getMethod("getDevicesForAttributes", android.media.AudioAttributes.class, boolean.class)
                        .invoke(null, attr, false);
            } catch (NoSuchMethodException e) {
                list = as.getMethod("getDevicesForAttributes", android.media.AudioAttributes.class).invoke(null, attr);
            }
            if (list instanceof java.util.List) {
                for (Object a : (java.util.List<?>) list) {
                    int t = (Integer) a.getClass().getMethod("getType").invoke(a);
                    if (DevicePicker.isBluetooth(t)) return t;
                }
            }
        } catch (Throwable e) {
            L.w("helper: active media type failed", e);
        }
        return -1;
    }

    /** 대기 규칙을 아직 시도하지 않은(또는 다시 빠진) 이어폰 종류 */
    private static final Set<Integer> TRIED = new HashSet<>();

    /** 이어폰을 꽂거나 뺐을 때를 위해 2초마다 다시 확인 */
    private static void tick() {
        try {
            // 앱이 지워지거나 업데이트되면(APK가 바뀌면) 규칙을 지우고 끝냄. 업데이트면 앱이 새 서버를 띄움
            String apk = System.getProperty("java.class.path", "");
            if (!apk.isEmpty() && !new java.io.File(apk.split(":")[0]).exists()) {
                L.i("helper: app removed or updated, exiting");
                FakeAuto.stop();
                ROUTER.release();
                SLOTS.release();
                System.exit(0);
                return;
            }
            FakeAuto.checkKeepAlive();
            if (!testMode && SlotRouter.supported()) {
                // 처음엔 꽂혀 있어서 대기 규칙을 못 만든 종류는, 빠진 뒤에 한 번 더 시도
                Set<Integer> present = new HashSet<>();
                for (AudioDeviceInfo d : PolicyRouter.outputDevicesStatic()) present.add(d.getType());
                TRIED.removeAll(present);
                for (int type : SlotRouter.earphoneTypes()) {
                    if (present.contains(type) || SLOTS.find(type) != null || TRIED.contains(type)) continue;
                    TRIED.add(type);
                    SLOTS.init(new int[]{type}, present);
                }
            }
            applyNow();
        } catch (Throwable t) {
            L.w("helper: tick failed", t);
        }
        main.postDelayed(RouterServer::tick, 2000);
    }
}
