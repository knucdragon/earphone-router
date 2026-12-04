package com.feather.earphone.core;

/** 권한 서버 원인 기록에서 소리 규칙 등록 순서를 읽음 (앞에 있는 규칙이 이김) */
public final class MixOrder {
    private MixOrder() {
    }

    /**
     * 등록된 소리 규칙 순서에서 오토(LOOP_BACK) 규칙이 우리 대기 규칙(RENDER·주소 없음)보다 앞인지.
     * 앞이면 권한 서버가 오토보다 늦게 켜진 것 → 다음 시동 때 오토가 새로 연결되면 저절로 맞춰짐. 판단할 수 없으면 null.
     */
    public static Boolean aaBeforeSlots(String helperDiag) {
        if (helperDiag == null) return null;
        int i = helperDiag.indexOf("[mixes]");
        if (i < 0) return null;
        int end = helperDiag.indexOf("[log]", i);
        String[] lines = helperDiag.substring(i, end < 0 ? helperDiag.length() : end).split("\n");
        int idx = 0, firstLoop = -1, firstSlot = -1;
        for (String line : lines) {
            if (!line.startsWith("Mix ")) continue;
            idx++;
            String flags = "", dev = "", addr = null;
            for (String f : line.split(" \\| ")) {
                if (f.startsWith("flags=")) flags = f;
                else if (f.startsWith("dev=")) dev = f;
                else if (f.startsWith("addr=")) addr = f.substring(5).trim();
            }
            boolean loop = flags.contains("LOOP_BACK") && !flags.contains("RENDER");
            boolean slot = flags.contains("RENDER") && !flags.contains("LOOP_BACK") && addr != null && addr.isEmpty()
                    && (dev.contains("USB") || dev.contains("BLUETOOTH_A2DP") || dev.contains("BLE_HEADSET")
                    || dev.contains("WIRED"));
            if (loop && firstLoop < 0) firstLoop = idx;
            if (slot && firstSlot < 0) firstSlot = idx;
        }
        if (firstLoop < 0) return null;
        return firstSlot < 0 || firstLoop < firstSlot;
    }

    /** 등록 순서를 짧게: R:기기(렌더) / L:기기(가로채기), 예) R:USB_HEADSET,R:BLUETOOTH_A2DP,L:REMOTE_SUBMIX */
    public static String compact(String helperDiag) {
        if (helperDiag == null) return "-";
        int i = helperDiag.indexOf("[mixes]");
        if (i < 0) return "-";
        int end = helperDiag.indexOf("[log]", i);
        StringBuilder b = new StringBuilder();
        for (String line : helperDiag.substring(i, end < 0 ? helperDiag.length() : end).split("\n")) {
            if (!line.startsWith("Mix ")) continue;
            String flags = "", dev = "";
            for (String f : line.split(" \\| ")) {
                if (f.startsWith("flags=")) flags = f;
                else if (f.startsWith("dev=")) dev = f.substring(4).trim();
            }
            if (b.length() > 0) b.append(',');
            b.append(flags.contains("LOOP_BACK") ? (flags.contains("RENDER") ? "LR:" : "L:") : "R:").append(dev);
        }
        return b.length() == 0 ? "-" : b.toString();
    }
}
