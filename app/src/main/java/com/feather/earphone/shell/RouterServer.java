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
        escapeAdbdGroup();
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
        L.i("helper: started uid=" + android.os.Process.myUid() + " port=" + port
                + " version=" + HelperProtocol.VERSION + (testMode ? " test" : ""));
        // 대기 규칙은 되도록 일찍(오토보다 먼저) 등록해 둠
        if (testMode) {
            SLOTS.init(new int[]{AudioDeviceInfo.TYPE_BUILTIN_SPEAKER}, new HashSet<>());
        } else {
            Set<Integer> present = new HashSet<>();
            for (AudioDeviceInfo d : PolicyRouter.outputDevicesStatic()) present.add(d.getType());
            SLOTS.init(SlotRouter.earphoneTypes(), present);
            for (int type : SlotRouter.earphoneTypes()) if (!present.contains(type)) TRIED.add(type);
        }
        L.i("helper: slots=" + SLOTS.capability());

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

        main.post(RouterServer::tick);
        Looper.loop();
    }

    /**
     * 무선 디버깅을 끄면 시스템이 adbd를 멈추면서 adbd 묶음(cgroup)에 든 프로세스를 모두 정리함.
     * 그 묶음에서 빠져나와야 무선 디버깅을 꺼도 계속 돌아감. (실행 명령에서도 한 번 하고, 여기서 한 번 더 함)
     */
    private static void escapeAdbdGroup() {
        String pid = String.valueOf(android.os.Process.myPid());
        StringBuilder done = new StringBuilder();
        for (String f : new String[]{"/acct/cgroup.procs", "/sys/fs/cgroup/cgroup.procs", "/dev/cg2_bpf/cgroup.procs"}) {
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                o.write((pid + "\n").getBytes(StandardCharsets.UTF_8));
                done.append(f).append(' ');
            } catch (Throwable ignored) {
                // 기기마다 있는 곳이 다름
            }
        }
        String now = "";
        try {
            now = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/proc/self/cgroup")),
                    StandardCharsets.UTF_8).trim().replace('\n', ';');
        } catch (Throwable ignored) {
        }
        L.i("helper: cgroup moved=[" + done.toString().trim() + "] now=" + now);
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
        }
        // 블루투스 기기가 둘 이상이면(차량 블루투스 + 이어폰 등) 종류만으로는 어느 기기인지 못 가리므로
        // 대기 규칙 대신 그 기기를 콕 집어 등록함
        int btCount = 0;
        for (AudioDeviceInfo d : outs) if (DevicePicker.isBluetooth(d.getType())) btCount++;
        Integer slotType = dev == null ? null
                : (DevicePicker.isBluetooth(dev.getType()) && btCount > 1 ? null : dev.getType());
        boolean viaSlot = SLOTS.route(slotType, uids);
        PolicyRouter.Result r = viaSlot
                ? ROUTER.apply(null, new int[0], null, Looper.getMainLooper())
                : ROUTER.apply(null, uids, dev, Looper.getMainLooper());
        String how = viaSlot ? "slot" : r.detail;
        String res = (r.ok ? "OK " : "FAIL ") + DevicePicker.label(dev).replace(' ', '_') + " " + how.replace(' ', '_');
        if (!how.startsWith("unchanged") && !how.equals(lastHow)) {
            L.i("helper: apply " + (r.ok ? "OK " : "FAIL ") + how + " device=" + DevicePicker.label(dev));
            lastHow = how;
        }
        lastResult = res.replace(' ', '|');
        return res;
    }

    private static String lastHow = "";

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
