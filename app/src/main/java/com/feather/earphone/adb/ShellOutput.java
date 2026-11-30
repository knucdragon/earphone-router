package com.feather.earphone.adb;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import io.github.muntashirakon.adb.AdbStream;

/** adb 셸 명령의 출력을 끝까지 읽음 */
public final class ShellOutput {
    private ShellOutput() {
    }

    /**
     * 명령이 끝나 adbd가 스트림을 닫으면 libadb는 -1 대신 "Stream closed." 예외를 던질 때가 있음.
     * 이건 정상 종료이므로 예외로 보지 않고 그때까지 읽은 내용을 돌려줌.
     * 명령이 끝나지 않으면 timeoutMs 뒤에 스트림을 닫고 그때까지 읽은 내용을 돌려줌.
     */
    public static String readAll(AdbStream s, long timeoutMs) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        InputStream in = s.openInputStream();
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(timeoutMs);
                s.close();
            } catch (Exception ignored) {
                // 정상 종료로 중간에 멈춤
            }
        }, "adb-read-timeout");
        watchdog.setDaemon(true);
        watchdog.start();
        byte[] buf = new byte[4096];
        try {
            while (true) {
                int n;
                try {
                    n = in.read(buf);
                } catch (IOException e) {
                    if (s.isClosed()) break; // 상대가 닫음 = 명령 끝
                    throw e;
                }
                if (n < 0) break;
                if (n > 0) bo.write(buf, 0, n);
            }
        } finally {
            watchdog.interrupt();
        }
        return bo.toString(StandardCharsets.UTF_8.name()).trim();
    }
}
