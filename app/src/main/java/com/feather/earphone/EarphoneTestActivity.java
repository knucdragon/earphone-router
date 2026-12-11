package com.feather.earphone;

import android.app.Activity;
import android.content.Intent;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.feather.earphone.core.DevicePicker;
import com.feather.earphone.core.HelperClient;
import com.feather.earphone.core.HelperProtocol;
import com.feather.earphone.core.L;
import com.feather.earphone.core.Prefs;
import com.feather.earphone.core.RouteProbe;

/**
 * '이어폰 연결 설정': 차 없이 폰에서 '오토가 먼저 연결된 뒤 이어폰을 뺐다 꽂는' 상황을 그대로 만들어 보고
 * 소리가 실제로 이어폰으로 바뀌는지 잼.
 * 1) 이어폰을 잠깐 뺌 → 2) 권한 서버가 오토 흉내를 켬(대기 규칙보다 뒤에 등록 = 실제 차와 같은 순서)
 * → 3) 다시 꽂음 → 이어폰으로 가는지 측정 → 4) 빼면 '차'로 돌아가는지 → 5) 한 번 더 꽂아 다시 이어폰으로 가는지
 * 어느 단계에서든 사용자가 먼저 빼거나 꽂으면 그 상태에 맞춰 안내를 바꾸고 이어서 진행함(실패로 치지 않음).
 */
public class EarphoneTestActivity extends Activity {
    private static final int SUBMIX = AudioDeviceInfo.TYPE_REMOTE_SUBMIX;

    private enum S {INTRO, CHECK, UNSUPPORTED, NEED_APPS, NEED_HELPER, UNPLUG, PREPARE, EARLY, PLUG, VERIFY, OK_UNPLUG,
        BACK_CHECK, REPLUG_FAST, DONE_OK, DONE_FAIL, ENV_FAIL}

    private volatile S state = S.INTRO;
    /** 1: 첫 번째 꽂기, 2: 한 번 더 꽂기 (뺐다 꽂아도 계속 되는지) */
    private volatile int round = 1;
    /** 화면에 쓸 이어폰 이름 ('C타입 이어폰' 등) */
    private volatile String earName = "이어폰";
    private volatile boolean startedWithEarphone;
    /** 실제 안드로이드 오토가 연결돼 있어서 그걸로 확인하는지 (아니면 오토 흉내 사용) */
    private volatile boolean realAa;
    /** 실패했을 때 모은 원인 기록과 판단 */
    private volatile String diag = "";
    private volatile boolean aaFirst;
    private volatile int lastStep;
    private volatile String detail = "";
    private volatile String slotInfo = "";
    private volatile boolean cancelled;
    private volatile boolean fakeOn;
    private Prefs prefs;
    private HelperClient hc;
    private AudioManager am;
    private LinearLayout root;
    private Thread worker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        hc = new HelperClient(prefs.helperToken(), prefs.helperPort());
        am = getSystemService(AudioManager.class);
        Ui.edgeToEdgeColors(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFitsSystemWindows(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        root.setPadding(p, Ui.dp(this, 20), p, Ui.dp(this, 32));
        sv.addView(root);
        setContentView(sv);
        start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 무선 디버깅 설정이나 앱 고르기를 하고 돌아온 경우 다시 시작
        if (state == S.NEED_HELPER || state == S.NEED_APPS) start();
    }

    @Override
    protected void onDestroy() {
        cancelled = true;
        if (fakeOn) new Thread(() -> hc.fakeAa(false)).start();
        super.onDestroy();
    }

    private void start() {
        if (worker != null && worker.isAlive()) return;
        cancelled = false;
        detail = "";
        worker = new Thread(this::flow, "earphone-test");
        worker.start();
    }

    private void set(S s) {
        state = s;
        if (s != S.DONE_FAIL && s != S.ENV_FAIL) lastStep = stepIndex();
        L.i("TESTRESULT earphonetest state=" + s + " " + detail);
        runOnUiThread(this::render);
    }

    /** 지금 연결된 이어폰 (C타입·유선·블루투스. 제외한 블루투스 기기는 뺌) */
    private AudioDeviceInfo earphone() {
        return DevicePicker.pick(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS), DevicePicker.MODE_AUTO,
                prefs.excludedBt());
    }

    private interface Cond {
        boolean ok();
    }

    /** 조건이 될 때까지 기다림. 오토 흉내가 켜져 있으면 20초마다 연장 요청을 보냄. 취소되면 false */
    private boolean waitFor(Cond c, long timeoutMs) throws InterruptedException {
        long end = timeoutMs <= 0 ? Long.MAX_VALUE : System.currentTimeMillis() + timeoutMs;
        long nextKeep = System.currentTimeMillis() + 20_000;
        while (!cancelled && System.currentTimeMillis() < end) {
            if (c.ok()) return true;
            if (fakeOn && System.currentTimeMillis() > nextKeep) {
                hc.fakeAa(true);
                nextKeep = System.currentTimeMillis() + 20_000;
            }
            Thread.sleep(500);
        }
        return !cancelled && c.ok();
    }

    /** 조건이 유지되는 동안 원하는 기기로 나갈 때까지 재 봄. 마지막으로 잰 기기 종류를 돌려줌 */
    private int waitRoute(int want, long timeoutMs, Cond still) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        long nextKeep = System.currentTimeMillis() + 20_000;
        int r = -1;
        int[] targets = targetUids();
        while (!cancelled && System.currentTimeMillis() < end && still.ok()) {
            r = RouteProbe.probe();
            if (want == SUBMIX ? r == SUBMIX : DevicePicker.sameKind(r, want)) return r;
            // 측정용 소리가 안 잡혀도, 고른 앱(스포티파이 등)의 실제 소리가 이어폰으로 나가고 있으면 성공
            if (want != SUBMIX && HelperClient.targetPlayingOn(hc.players(), targets, want)) return want;
            if (fakeOn && System.currentTimeMillis() > nextKeep) {
                hc.fakeAa(true);
                nextKeep = System.currentTimeMillis() + 20_000;
            }
            Thread.sleep(600);
        }
        return r;
    }

    /** 고른 앱들의 uid */
    private int[] targetUids() {
        java.util.List<Integer> list = new java.util.ArrayList<>();
        for (String pkg : prefs.targets()) {
            try {
                list.add(getPackageManager().getApplicationInfo(pkg, 0).uid);
            } catch (Exception ignored) {
            }
        }
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i);
        return out;
    }

    static String earName(AudioDeviceInfo d) {
        if (d == null) return "이어폰";
        int t = d.getType();
        if (DevicePicker.isUsb(t)) return "C타입 이어폰";
        if (DevicePicker.isWired(t)) return "유선 이어폰";
        if (DevicePicker.isBluetooth(t)) return "블루투스 이어폰";
        return "이어폰";
    }

    private void flow() {
        try {
            AudioDeviceInfo first = earphone();
            startedWithEarphone = first != null;
            if (first != null) earName = earName(first);
            round = 1;
            set(S.INTRO);
            Thread.sleep(2200);
            set(S.CHECK);
            if (Build.VERSION.SDK_INT < 35) {
                set(S.UNSUPPORTED);
                return;
            }
            if (prefs.targets().isEmpty()) {
                set(S.NEED_APPS);
                return;
            }
            if (hc.ping() != HelperProtocol.VERSION) {
                set(S.NEED_HELPER);
                return;
            }
            // 권한 서버 방식으로 켜 둠 (설정 대상)
            boolean changed = false;
            if (!prefs.enabled()) {
                prefs.setEnabled(true);
                changed = true;
            }
            if (prefs.way() != Prefs.WAY_HELPER) {
                prefs.setWay(Prefs.WAY_HELPER);
                changed = true;
            }
            if (changed) {
                RouterService.refresh(this);
                Thread.sleep(2000);
            }

            // 1) 잠깐 빼기 (차에서 '오토 먼저'인 상태를 만들려면 이어폰이 빠져 있어야 함)
            if (earphone() != null) {
                set(S.UNPLUG);
                if (!waitFor(() -> earphone() == null, 0)) return;
            }

            // 2) 오토 흉내 켜기
            set(S.PREPARE);
            Thread.sleep(4500); // 이어폰이 빠진 뒤 권한 서버가 대기 규칙을 준비할 시간 (2초마다 확인함)
            String slots = hc.slots();
            slotInfo = slots == null ? "-" : slots;
            // 실제 오토가 이미 연결돼 있으면(이어폰이 빠진 지금 이 앱 소리가 오토로 가면) 실제 오토로 확인함
            realAa = earphone() == null && RouteProbe.probe() == SUBMIX;
            if (!realAa) {
                String r = hc.fakeAa(true);
                if (r == null || !r.startsWith("OK")) {
                    detail = "오토 흉내를 켜지 못했어요 (" + r + ")";
                    collectDiag();
                    set(S.ENV_FAIL);
                    return;
                }
                fakeOn = true;
            }
            // 오토 흉내가 소리를 가로채는지 (이어폰이 빠져 있을 때만 잴 수 있음)
            while (true) {
                if (earphone() != null) {
                    set(S.EARLY);
                    if (!waitFor(() -> earphone() == null, 0)) return;
                    continue;
                }
                int routed = waitRoute(SUBMIX, 8000, () -> earphone() == null);
                if (cancelled) return;
                if (routed == SUBMIX) break;
                if (earphone() != null) continue; // 재는 중에 꽂음 → 다시 빼 달라고 함
                detail = "오토 흉내가 소리를 가로채지 못했어요 (측정값 " + routed + ")";
                collectDiag();
                set(S.ENV_FAIL);
                return;
            }

            // 3) 꽂기 → 이어폰으로 가는지 / 4) 빼기 → 차로 돌아가는지 / 5) 한 번 더 꽂기
            for (round = 1; round <= 2; round++) {
                set(S.PLUG);
                if (!waitFor(() -> earphone() != null, 0)) return;
                while (true) {
                    AudioDeviceInfo dev = earphone();
                    if (dev == null) { // 재기 전에 다시 뺌 → 꽂아 달라고 함
                        set(S.PLUG);
                        if (!waitFor(() -> earphone() != null, 0)) return;
                        continue;
                    }
                    earName = earName(dev);
                    int want = dev.getType();
                    set(S.VERIFY);
                    int routed = waitRoute(want, 12_000, () -> earphone() != null);
                    if (cancelled) return;
                    if (DevicePicker.sameKind(routed, want)) break;
                    if (earphone() == null) continue; // 재는 중에 뺌 → 실패 아님, 다시 꽂으면 이어서 잼
                    boolean slot = hasSlot(slotInfo, want);
                    detail = slot
                            ? "대기 규칙은 준비됐는데 소리가 " + earName + "으로 가지 않았어요 (측정값 " + routed + ")"
                            : "이 폰은 " + earName + "을 빼 둔 상태에서는 대기 규칙을 받아 주지 않아요";
                    collectDiag();
                    // 오토가 권한 서버보다 먼저 연결돼 있던 경우는 폰 한계가 아니므로 결과로 남기지 않음
                    if (!aaFirst) prefs.setLateTest("fail|" + want + "|" + (slot ? "route" : "noslot"));
                    set(S.DONE_FAIL);
                    return;
                }
                RouterService.playTone(this);
                if (round == 2) break;
                set(S.OK_UNPLUG);
                if (!waitFor(() -> earphone() == null, 0)) return;
                while (true) {
                    set(S.BACK_CHECK);
                    int back = waitRoute(SUBMIX, 8000, () -> earphone() == null);
                    if (cancelled) return;
                    if (back == SUBMIX) break;
                    if (earphone() != null) { // 확인 전에 다시 꽂음 → 한 번 더 빼 달라고 함
                        set(S.REPLUG_FAST);
                        if (!waitFor(() -> earphone() == null, 0)) return;
                        continue;
                    }
                    detail = "이어폰을 뺐는데 소리가 차로 돌아가지 않았어요 (측정값 " + back + ")";
                    collectDiag();
                    prefs.setLateTest("fail|back");
                    set(S.DONE_FAIL);
                    return;
                }
            }
            prefs.setLateTest("ok|" + earName);
            set(S.DONE_OK);
        } catch (InterruptedException ignored) {
            // 화면을 닫음
        } catch (Throwable t) {
            L.w("earphone test failed", t);
            detail = "오류: " + t.getMessage();
            collectDiag();
            set(S.ENV_FAIL);
        } finally {
            if (fakeOn) {
                hc.fakeAa(false);
                fakeOn = false;
            }
            RouterService.refresh(getApplicationContext());
        }
    }

    /** 원인 기록: 권한 서버 상태·출력 기기·등록된 소리 규칙 순서 + 이 화면의 측정값 */
    private void collectDiag() {
        StringBuilder b = new StringBuilder();
        b.append("[test] state=").append(state).append(" round=").append(round).append(" realAa=").append(realAa)
                .append(" fakeOn=").append(fakeOn).append(" detail=").append(detail).append('\n');
        b.append("[app outputs]");
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            b.append(' ').append(d.getType()).append(':').append(d.getProductName());
        }
        b.append('\n');
        b.append("[adb] usb=").append(com.feather.earphone.adb.AdbActions.usbDebuggingOn(this) ? 1 : 0)
                .append(" wifi=").append(com.feather.earphone.adb.AdbActions.wirelessDebuggingOn(this) ? 1 : 0)
                .append(" blocked=").append(com.feather.earphone.adb.AdbActions.debuggingBlocked(this)).append('\n');
        String h = hc.diag();
        b.append(h == null ? "[helper] 응답 없음\n" : h);
        diag = b.toString();
        Boolean first = com.feather.earphone.core.MixOrder.aaBeforeSlots(h);
        aaFirst = first != null && first;
        prefs.setLastDiag(diag);
        L.i("TESTRESULT earphonetest diag aaFirst=" + aaFirst + "\n" + diag);
    }

    private static boolean hasSlot(String slots, int type) {
        if (slots == null) return false;
        for (String t : slots.split(",")) {
            if (t.trim().equals(String.valueOf(type))) return true;
        }
        return false;
    }

    // ── 화면 ──

    /** 위쪽 진행 막대에 쓸 단계 (0~5) */
    private int stepIndex() {
        switch (state) {
            case UNPLUG:
            case PREPARE:
            case EARLY:
                return 1;
            case PLUG:
            case VERIFY:
                return round == 1 ? 2 : 4;
            case OK_UNPLUG:
            case BACK_CHECK:
            case REPLUG_FAST:
                return 3;
            case DONE_OK:
                return 5;
            case DONE_FAIL:
            case ENV_FAIL:
                return lastStep;
            default:
                return 0;
        }
    }

    private void render() {
        root.removeAllViews();
        root.addView(Ui.text(this, "이어폰 연결 설정", 24, Ui.TEXT, true));
        TextView d = Ui.text(this, "오토가 연결된 상태에서 이어폰을 뺐다 꽂아도 자동으로 바뀌는지, 차 없이 폰에서 "
                + "그대로 해 보고 확인해요. 1분이면 끝나요.", 15, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        root.addView(d);

        LinearLayout bar = Ui.row(this);
        int step = stepIndex();
        for (int i = 0; i < 6; i++) {
            android.view.View seg = new android.view.View(this);
            seg.setBackground(Ui.round(i <= step ? Ui.ACCENT : Ui.LINE, Ui.dp(this, 2)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 4), 1);
            if (i > 0) lp.leftMargin = Ui.dp(this, 6);
            bar.addView(seg, lp);
        }
        bar.setPadding(0, 0, 0, Ui.dp(this, 4));
        root.addView(bar);

        LinearLayout c = Ui.card(this);
        switch (state) {
            case INTRO:
                if (startedWithEarphone) {
                    c.addView(Ui.infoRow(this, R.drawable.ic_stat_earphone, Ui.ACCENT, 0xFFFFFFFF,
                            "지금 " + earName + "이 연결돼 있어요", "연결 설정을 시작할게요."));
                } else {
                    c.addView(Ui.infoRow(this, R.drawable.ic_stat_earphone, Ui.ACCENT, 0xFFFFFFFF,
                            "이어폰 연결 설정을 시작할게요", "C타입 이어폰을 옆에 준비해 주세요."));
                }
                break;
            case CHECK:
                waiting(c, "준비하는 중…", null);
                break;
            case UNSUPPORTED:
                c.addView(Ui.infoRow(this, R.drawable.ic_shield, Ui.WARN_SOFT, Ui.WARN, "안드로이드 15 이상에서만 돼요",
                        "이 폰에서는 이어폰을 오토보다 먼저 꽂아 주세요."));
                closeButton(c);
                break;
            case NEED_APPS:
                c.addView(Ui.infoRow(this, R.drawable.ic_music, Ui.ACCENT_SOFT, Ui.ACCENT, "먼저 앱을 골라 주세요",
                        "이어폰으로 보낼 앱이 있어야 설정할 수 있어요."));
                Button pick = Ui.button(this, "앱 고르기", true);
                pick.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
                c.addView(pick);
                break;
            case NEED_HELPER:
                c.addView(Ui.infoRow(this, R.drawable.ic_shield, Ui.ACCENT_SOFT, Ui.ACCENT,
                        "무선 디버깅 설정이 한 번 필요해요",
                        "오토가 연결된 상태에서 이어폰을 뺐다 꽂아도 바뀌게 하려면 필요해요. 끝나면 여기로 돌아와서 이어서 해요."));
                Button setup = Ui.button(this, "설정 시작 (3분)", true);
                setup.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)
                        .putExtra(SetupActivity.EXTRA_RETURN, true)));
                c.addView(setup);
                break;
            case UNPLUG:
                c.addView(Ui.infoRow(this, R.drawable.ic_stat_earphone, Ui.ACCENT_SOFT, Ui.ACCENT,
                        earName + "을 잠깐 빼 주세요",
                        "차에서 오토가 먼저 연결된 상태를 만들려고 해요. 빼면 자동으로 넘어가요."));
                break;
            case PREPARE:
                waiting(c, "준비하는 중…", "안드로이드 오토가 연결돼 있으면 실제 오토로, 없으면 폰 안의 '오토 흉내'로 "
                        + "확인해요. 아직 꽂지 말고 기다려 주세요.");
                break;
            case EARLY:
                c.addView(Ui.infoRow(this, R.drawable.ic_stat_earphone, Ui.WARN_SOFT, Ui.WARN, "조금 일찍 꽂았어요",
                        "한 번만 뺐다가, '다시 꽂아 주세요'가 나오면 꽂아 주세요."));
                break;
            case PLUG:
                if (round == 1) {
                    c.addView(Ui.infoRow(this, R.drawable.ic_stat_earphone, Ui.ACCENT, 0xFFFFFFFF,
                            "이제 " + earName + "을 다시 꽂아 주세요", "꽂으면 자동으로 재요."));
                    c.addView(Ui.box(this, realAa ? "✓ 실제 안드로이드 오토 연결됨 — 실제 오토로 확인해요"
                                    : "✓ 오토 흉내 연결됨 — 지금은 차에서 오토가 먼저 연결된 상태와 같아요",
                            Ui.OK_SOFT, Ui.OK));
                    boolean usbSlot = hasSlot(slotInfo, AudioDeviceInfo.TYPE_USB_HEADSET)
                            || hasSlot(slotInfo, AudioDeviceInfo.TYPE_USB_DEVICE);
                    c.addView(Ui.box(this, "C타입 이어폰 대기 규칙: " + (usbSlot ? "준비됨" : "없음 (그래도 끝까지 재 봐요)"),
                            usbSlot ? Ui.ACCENT_SOFT : Ui.WARN_SOFT, usbSlot ? Ui.ACCENT : Ui.WARN));
                } else {
                    c.addView(Ui.infoRow(this, R.drawable.ic_stat_earphone, Ui.ACCENT, 0xFFFFFFFF,
                            "한 번 더 꽂아 보세요", "뺐다 꽂아도 계속 자동으로 바뀌는지 확인해요."));
                    c.addView(Ui.box(this, "✓ 이어폰으로 바뀜  ✓ 빼면 차로 돌아감", Ui.OK_SOFT, Ui.OK));
                }
                break;
            case VERIFY:
                waiting(c, "소리가 어디로 나가는지 재는 중…", "재는 동안 빼도 괜찮아요. 다시 꽂으면 이어서 재요.");
                break;
            case OK_UNPLUG:
                c.addView(Ui.infoRow(this, R.drawable.ic_check, Ui.OK_SOFT, Ui.OK, "이어폰으로 바뀌었어요!",
                        "'도-미-솔'이 들렸나요? 이번엔 이어폰을 빼 보세요. 차로 돌아가는지 확인해요."));
                break;
            case BACK_CHECK:
                waiting(c, "차로 돌아가는지 재는 중…", null);
                break;
            case REPLUG_FAST:
                c.addView(Ui.infoRow(this, R.drawable.ic_stat_earphone, Ui.WARN_SOFT, Ui.WARN, "조금 빨리 꽂았어요",
                        "한 번만 더 빼 주세요. 차로 돌아가는지 확인하고 바로 다음으로 넘어가요."));
                break;
            case DONE_OK:
                c.addView(Ui.infoRow(this, R.drawable.ic_check, Ui.OK, 0xFFFFFFFF, "연결 설정 끝!",
                        "오토가 연결된 상태에서도 " + earName + "을 꽂으면 이어폰으로, 빼면 차로 자동으로 바뀌어요. "
                                + "몇 번을 뺐다 꽂아도 똑같아요."));
                closeButton(c);
                break;
            case DONE_FAIL:
                if (aaFirst) {
                    c.addView(Ui.infoRow(this, R.drawable.ic_car, Ui.WARN_SOFT, Ui.WARN,
                            "권한 서버가 오토보다 늦게 켜졌어요",
                            "그래서 이번 운전에서는 안 바뀌었어요. 폰 한계가 아니라 켜진 순서 때문이에요."));
                    c.addView(Ui.box(this, "오토를 따로 껐다 켤 필요는 없어요. 다음에 시동을 걸면 오토가 새로 연결되면서 "
                            + "순서가 저절로 맞춰지고, 그때부터는 오토 연결 중에 이어폰을 뺐다 꽂아도 바로 바뀌어요.",
                            Ui.ACCENT_SOFT, Ui.ACCENT));
                    diagBox(c);
                    closeButton(c);
                    break;
                } else {
                    c.addView(Ui.infoRow(this, R.drawable.ic_shield, Ui.WARN_SOFT, Ui.WARN,
                            "이 폰에서는 자동으로 안 바뀌었어요", detail));
                    c.addView(Ui.box(this, "이어폰을 오토보다 먼저 꽂으면 정상으로 동작해요. 차에서는 시동 걸기 전에 꽂아 주세요.",
                            Ui.GRAY_SOFT, Ui.SUB));
                }
                diagBox(c);
                retryButtons(c);
                break;
            case ENV_FAIL:
                c.addView(Ui.infoRow(this, R.drawable.ic_shield, Ui.WARN_SOFT, Ui.WARN, "설정을 이어 가지 못했어요", detail));
                diagBox(c);
                retryButtons(c);
                break;
        }
        root.addView(c);

        TextView tech = Ui.text(this, "대기 규칙: " + (slotInfo.isEmpty() ? "-" : slotInfo) + " · 단계: " + state,
                11, Ui.SUB, false);
        tech.setGravity(Gravity.CENTER);
        tech.setPadding(0, Ui.dp(this, 12), 0, 0);
        root.addView(tech);
    }

    /** 원인 기록 보기 + 복사 */
    private void diagBox(LinearLayout c) {
        String d = diag;
        if (d == null || d.isEmpty()) return;
        LinearLayout box = Ui.box(this, null, Ui.GRAY_SOFT, Ui.SUB);
        box.addView(Ui.text(this, "원인 기록 ('기록 복사'를 눌러 보내 주세요)", 13, Ui.SUB, true));
        String tail = d.length() > 1200 ? d.substring(0, 1200) + "…" : d;
        TextView t = Ui.text(this, tail, 10, Ui.TEXT, false);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        box.addView(t);
        c.addView(box);
        Button copy = Ui.button(this, "기록 복사", false);
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("깃털 이어폰 기록", d));
            Ui.toast(this, "복사했어요. 채팅에 붙여 넣어 주세요");
        });
        c.addView(copy);
    }

    private void waiting(LinearLayout c, String title, String sub) {
        LinearLayout r = Ui.row(this);
        ProgressBar pb = new ProgressBar(this);
        r.addView(pb, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
        TextView t = Ui.text(this, title, 17, Ui.TEXT, true);
        t.setPadding(Ui.dp(this, 12), 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        c.addView(r);
        if (sub != null) c.addView(Ui.box(this, sub, Ui.GRAY_SOFT, Ui.SUB));
    }

    private void closeButton(LinearLayout c) {
        Button b = Ui.button(this, "닫기", true);
        b.setOnClickListener(v -> finish());
        c.addView(b);
    }

    private void retryButtons(LinearLayout c) {
        Button again = Ui.button(this, "다시 하기", true);
        again.setOnClickListener(v -> start());
        c.addView(again);
        Button close = Ui.textButton(this, "닫기");
        close.setOnClickListener(v -> finish());
        c.addView(close);
    }
}
