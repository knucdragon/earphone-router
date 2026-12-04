package com.feather.earphone.core;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** 권한 서버에 명령을 보내는 앱 쪽 클라이언트. 네트워크 작업이라 반드시 작업 스레드에서 부름. */
public final class HelperClient {
    private final String token;
    private final int port;

    public HelperClient(String token, int port) {
        this.token = token;
        this.port = port;
    }

    /** 명령을 차례로 보내고 응답을 돌려줌. 서버가 없으면 null. */
    public List<String> send(String... commands) {
        return sendWithTimeout(20000, commands);
    }

    private List<String> sendWithTimeout(int readTimeoutMs, String... commands) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 1500);
            s.setSoTimeout(readTimeoutMs);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            OutputStream out = s.getOutputStream();
            out.write(("AUTH " + token + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
            String auth = in.readLine();
            if (!"OK".equals(auth)) return null;
            List<String> res = new ArrayList<>();
            for (String c : commands) {
                out.write((c + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                res.add(in.readLine());
            }
            return res;
        } catch (Exception e) {
            return null;
        }
    }

    /** 서버가 살아 있으면 버전, 없으면 -1 */
    public int ping() {
        return ping(5000);
    }

    /** @param readTimeoutMs 응답을 기다릴 최대 시간 */
    public int ping(int readTimeoutMs) {
        List<String> r = sendWithTimeout(readTimeoutMs, "PING");
        if (r == null || r.isEmpty() || r.get(0) == null || !r.get(0).startsWith("PONG ")) return -1;
        try {
            return Integer.parseInt(r.get(0).split(" ")[1]);
        } catch (Exception e) {
            return -1;
        }
    }

    public String set(int mode, java.util.Set<String> excludedBt, int[] uids) {
        String ex = excludedBt == null || excludedBt.isEmpty() ? "-" : String.join(",", excludedBt);
        StringBuilder u = new StringBuilder();
        for (int x : uids) {
            if (u.length() > 0) u.append(',');
            u.append(x);
        }
        List<String> r = send("SET " + mode + " " + ex + " " + (u.length() == 0 ? "-" : u));
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    /** PING 응답 전체 (서버가 없으면 null) */
    public String info() {
        List<String> r = send("PING");
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    /** 대기 규칙이 등록된 이어폰 종류 ("-"면 없음, null이면 서버 없음) */
    public String slots() {
        String i = info();
        if (i == null) return null;
        int k = i.indexOf("slots=");
        return k < 0 ? "-" : i.substring(k + 6).trim();
    }

    public String sim(boolean connected) {
        List<String> r = send("SIM " + (connected ? 1 : 0));
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    public String reapply() {
        List<String> r = send("REAPPLY");
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    /** 지금 재생 중인 소리와 나가는 기기 ("uid:용도:상태:기기종류" 공백 구분). 서버가 없으면 null */
    public String players() {
        List<String> r = sendWithTimeout(5000, "PLAYERS");
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    /** 고른 앱 중 하나라도 지금 재생 중이고, 원하는 이어폰과 같은 갈래로 나가고 있는지 */
    public static boolean targetPlayingOn(String players, int[] uids, int wantType) {
        if (players == null || uids == null) return false;
        for (String p : players.split(" ")) {
            String[] f = p.split(":");
            if (f.length < 4) continue;
            try {
                int uid = Integer.parseInt(f[0]);
                int state = Integer.parseInt(f[2]);
                int dev = Integer.parseInt(f[3]);
                if (state != 2) continue;
                for (int u : uids) {
                    if (u == uid && DevicePicker.sameKind(dev, wantType)) return true;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return false;
    }

    /** 원인 기록 (여러 줄). 서버가 없으면 null */
    public String diag() {
        List<String> r = sendWithTimeout(20000, "DIAG");
        return r == null || r.isEmpty() || r.get(0) == null ? null : r.get(0).replace("\\n", "\n");
    }

    /** 점검용 오토 흉내 켜기(연장)/끄기. "OK on" / "OK off" / "FAIL …", 서버가 없으면 null */
    public String fakeAa(boolean on) {
        List<String> r = send("FAKEAA " + (on ? 1 : 0));
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    public void stop() {
        send("STOP");
    }
}
