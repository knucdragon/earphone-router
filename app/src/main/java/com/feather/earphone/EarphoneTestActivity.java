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
 * 'C타입 이어폰 점검': 차 없이 폰에서 '오토가 먼저 연결된 뒤 이어폰을 꽂는' 상황을 그대로 만들어 보고
 * 소리가 실제로 이어폰으로 바뀌는지 잼.
 * 1) 이어폰을 뺌 → 2) 권한 서버가 오토 흉내를 켬(대기 규칙보다 뒤에 등록 = 실제 차와 같은 순서)
 * → 3) 이어폰을 꽂음 → 4) 이 앱 소리가 어디로 나가는지 측정 → 5) 이어폰을 빼면 다시 '차'로 가는지 확인
 */
public class EarphoneTestActivity extends Activity {
    private static final int SUBMIX = AudioDeviceInfo.TYPE_REMOTE_SUBMIX;

    private enum S {CHECK, UNSUPPORTED, NEED_APPS, NEED_HELPER, UNPLUG, PREPARE, PLUG, VERIFY, OK_UNPLUG, DONE_OK,
        DONE_FAIL, ENV_FAIL}

    private volatile S state = S.CHECK;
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

    /** 원하는 기기로 나갈 때까지 몇 번 재 봄. 마지막으로 잰 기기 종류를 돌려줌 */
    private int waitRoute(int want, long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        int r = -1;
        while (!cancelled && System.currentTimeMillis() < end) {
            r = RouteProbe.probe();
            if (r == want) return r;
            Thread.sleep(700);
        }
        return r;
    }

    private void flow() {
        try {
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
            // 권한 서버 방식으로 켜 둠 (점검 대상)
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

            if (earphone() != null) {
                set(S.UNPLUG);
                if (!waitFor(() -> earphone() == null, 0)) return;
            }

            set(S.PREPARE);
            // 이어폰이 빠진 뒤 권한 서버가 대기 규칙을 준비할 시간 (2초마다 확인함)
            Thread.sleep(4500);
            String slots = hc.slots();
            slotInfo = slots == null ? "-" : slots;
            String r = hc.fakeAa(true);
            if (r == null || !r.startsWith("OK")) {
                detail = "오토 흉내를 켜지 못했어요 (" + r + ")";
                set(S.ENV_FAIL);
                return;
            }
            fakeOn = true;
            int routed = waitRoute(SUBMIX, 8000);
            if (cancelled) return;
            if (routed != SUBMIX) {
                detail = "오토 흉내가 소리를 가로채지 못했어요 (측정값 " + routed + ")";
                set(S.ENV_FAIL);
                return;
            }

            set(S.PLUG);
            if (!waitFor(() -> earphone() != null, 0)) return;
            AudioDeviceInfo dev = earphone();
            if (dev == null) return;
            int want = dev.getType();
            set(S.VERIFY);
            routed = waitRoute(want, 12_000);
            if (cancelled) return;
            String label = DevicePicker.label(dev);
            if (routed != want) {
                boolean hasSlot = hasSlot(slotInfo, want);
                detail = hasSlot
                        ? "대기 규칙은 준비됐는데 소리가 " + label + "로 가지 않았어요 (측정값 " + routed + ")"
                        : "이 폰은 " + label + "을 빼 둔 상태에서는 대기 규칙을 받아 주지 않아요";
                prefs.setLateTest("fail|" + want + "|" + (hasSlot ? "route" : "noslot"));
                set(S.DONE_FAIL);
                return;
            }
            RouterService.playTone(this);
            detail = label;
            set(S.OK_UNPLUG);
            if (!waitFor(() -> earphone() == null, 0)) return;
            int back = waitRoute(SUBMIX, 8000);
            if (cancelled) return;
            detail = back == SUBMIX ? label : label + " (이어폰을 뺀 뒤 측정값 " + back + ")";
            prefs.setLateTest((back == SUBMIX ? "ok|" : "fail|") + want + (back == SUBMIX ? "" : "|back"));
            set(back == SUBMIX ? S.DONE_OK : S.DONE_FAIL);
        } catch (InterruptedException ignored) {
            // 화면을 닫음
        } catch (Throwable t) {
            L.w("earphone test failed", t);
            detail = "오류: " + t.getMessage();
            set(S.ENV_FAIL);
        } finally {
            if (fakeOn) {
                hc.fakeAa(false);
                fakeOn = false;
            }
            RouterService.refresh(getApplicationContext());
        }
    }

    private static boolean hasSlot(String slots, int type) {
        if (slots == null) return false;
        for (String t : slots.split(",")) {
            if (t.trim().equals(String.valueOf(type))) return true;
        }
        return false;
    }

    // ── 화면 ──

    private void render() {
        root.removeAllViews();
        root.addView(Ui.text(this, "C타입 이어폰 점검", 24, Ui.TEXT, true));
        TextView d = Ui.text(this, "차 없이 '오토가 먼저 연결된 뒤 이어폰을 꽂는' 상황을 폰에서 그대로 만들어 보고, "
                + "소리가 정말 이어폰으로 바뀌는지 재요. 1분이면 끝나요.", 15, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 16));
        root.addView(d);

        LinearLayout c = Ui.card(this);
        switch (state) {
            case CHECK:
                waiting(c, "확인하는 중…", null);
                break;
            case UNSUPPORTED:
                c.addView(Ui.infoRow(this, R.drawable.ic_shield, Ui.WARN_SOFT, Ui.WARN, "안드로이드 15 이상에서만 돼요",
                        "이 폰에서는 이어폰을 오토보다 먼저 꽂아 주세요."));
                closeButton(c);
                break;
            case NEED_APPS:
                c.addView(Ui.infoRow(this, R.drawable.ic_music, Ui.ACCENT_SOFT, Ui.ACCENT, "먼저 앱을 골라 주세요",
                        "이어폰으로 보낼 앱이 있어야 점검할 수 있어요."));
                Button pick = Ui.button(this, "앱 고르기", true);
                pick.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
                c.addView(pick);
                break;
            case NEED_HELPER:
                c.addView(Ui.infoRow(this, R.drawable.ic_shield, Ui.WARN_SOFT, Ui.WARN, "권한 서버가 꺼져 있어요",
                        "오토 연결 뒤에 꽂은 이어폰으로 바꾸려면 무선 디버깅 설정(권한 서버)이 필요해요."));
                Button setup = Ui.button(this, "무선 디버깅 설정", true);
                setup.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)));
                c.addView(setup);
                break;
            case UNPLUG:
                c.addView(Ui.infoRow(this, R.drawable.ic_stat_earphone, Ui.ACCENT_SOFT, Ui.ACCENT, "이어폰을 빼 주세요",
                        "C타입 이어폰은 빼고, 블루투스 이어폰은 연결을 끊어 주세요. 빠지면 자동으로 넘어가요."));
                break;
            case PREPARE:
                waiting(c, "오토 흉내를 켜는 중…", "폰 안에 '안드로이드 오토 흉내'를 잠깐 켜요. "
                        + "점검하는 동안에는 다른 앱 소리가 안 나와요.");
                break;
            case PLUG:
                c.addView(Ui.infoRow(this, R.drawable.ic_stat_earphone, Ui.ACCENT, 0xFFFFFFFF,
                        "이제 C타입 이어폰을 꽂아 주세요", "꽂으면 자동으로 재요."));
                c.addView(Ui.box(this, "✓ 오토 흉내 연결됨 — 지금은 차에서 오토가 먼저 연결된 상태와 같아요",
                        Ui.OK_SOFT, Ui.OK));
                boolean usbSlot = hasSlot(slotInfo, AudioDeviceInfo.TYPE_USB_HEADSET)
                        || hasSlot(slotInfo, AudioDeviceInfo.TYPE_USB_DEVICE);
                c.addView(Ui.box(this, "C타입 이어폰 대기 규칙: " + (usbSlot ? "준비됨" : "없음 (그래도 끝까지 재 봐요)"),
                        usbSlot ? Ui.ACCENT_SOFT : Ui.WARN_SOFT, usbSlot ? Ui.ACCENT : Ui.WARN));
                break;
            case VERIFY:
                waiting(c, "소리가 어디로 나가는지 재는 중…", null);
                break;
            case OK_UNPLUG:
                c.addView(Ui.infoRow(this, R.drawable.ic_check, Ui.OK_SOFT, Ui.OK, "이어폰으로 바뀌었어요!",
                        "이어폰에서 '도-미-솔'이 들렸나요? 마지막으로 이어폰을 빼 보세요. 다시 차로 돌아가는지 확인해요."));
                break;
            case DONE_OK:
                c.addView(Ui.infoRow(this, R.drawable.ic_check, Ui.OK, 0xFFFFFFFF, "이 폰은 돼요",
                        "오토가 먼저 연결돼 있어도 " + detail + "을 꽂으면 바로 이어폰으로 바뀌고, 빼면 차로 돌아가요."));
                closeButton(c);
                break;
            case DONE_FAIL:
                c.addView(Ui.infoRow(this, R.drawable.ic_shield, Ui.WARN_SOFT, Ui.WARN, "이 폰에서는 자동으로 안 바뀌었어요",
                        detail));
                c.addView(Ui.box(this, "이어폰을 오토보다 먼저 꽂으면 정상으로 동작해요. 차에서는 시동 걸기 전에 꽂아 주세요.",
                        Ui.GRAY_SOFT, Ui.SUB));
                retryButtons(c);
                break;
            case ENV_FAIL:
                c.addView(Ui.infoRow(this, R.drawable.ic_shield, Ui.WARN_SOFT, Ui.WARN, "점검을 시작하지 못했어요", detail));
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
