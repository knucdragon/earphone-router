package com.feather.earphone;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.feather.earphone.core.DevicePicker;
import com.feather.earphone.core.Prefs;

import java.util.List;
import java.util.Set;

/** 메인 화면: 켜기/끄기 + 지금 상태 + 고른 앱. 나머지는 '자세한 설정'에 접어 둠. */
public class MainActivity extends Activity {
    static final String EXTRA_EXPAND = "expand";

    private Prefs prefs;
    private LinearLayout root;
    private boolean advancedOpen;
    private final BroadcastReceiver statusReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            render();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        if (!prefs.onboarded()) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }
        advancedOpen = getIntent().getBooleanExtra(EXTRA_EXPAND, false);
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
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra(EXTRA_EXPAND, false)) advancedOpen = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (root == null) return;
        registerReceiver(statusReceiver, new IntentFilter(RouterService.STATUS_CHANGED), RECEIVER_NOT_EXPORTED);
        getSystemService(AudioManager.class).registerAudioDeviceCallback(plugCallback, null);
        // 켜져 있으면 서비스가 살아 있는지 확인 (강제 종료된 뒤 다시 연 경우 등)
        if (prefs.enabled()) RouterService.refresh(this);
        render();
    }

    @Override
    protected void onPause() {
        if (root != null) {
            unregisterReceiver(statusReceiver);
            getSystemService(AudioManager.class).unregisterAudioDeviceCallback(plugCallback);
        }
        super.onPause();
    }

    private void render() {
        root.removeAllViews();
        root.addView(Ui.text(this, "깃털 이어폰", 26, Ui.TEXT, true));
        TextView sub = Ui.text(this, "내비는 차로, 고른 앱은 내 이어폰으로", 14, Ui.SUB, false);
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 16));
        root.addView(sub);
        root.addView(statusCard());
        root.addView(appsCard());
        root.addView(advancedCard());
    }

    // ── 켜기/끄기와 지금 상태 ──
    private View statusCard() {
        LinearLayout c = Ui.card(this);
        boolean on = prefs.enabled();
        LinearLayout r = Ui.row(this);
        r.addView(Ui.badge(this, R.drawable.ic_stat_earphone, on ? Ui.ACCENT : Ui.LINE, 0xFFFFFFFF, 44));
        TextView t = Ui.text(this, on ? "켜져 있어요" : "꺼져 있어요", 20, Ui.TEXT, true);
        t.setPadding(Ui.dp(this, 14), 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch sw = new Switch(this);
        sw.setChecked(on);
        sw.setScaleX(1.15f);
        sw.setScaleY(1.15f);
        sw.setOnCheckedChangeListener((b, checked) -> {
            prefs.setEnabled(checked);
            RouterService.refresh(this);
            if (checked && prefs.way() == Prefs.WAY_HELPER && !prefs.paired()) {
                startActivity(new Intent(this, SetupActivity.class));
            }
            root.postDelayed(this::render, 700);
        });
        r.addView(sw);
        r.setOnClickListener(v -> sw.toggle());
        c.addView(r);

        String status = on ? prefs.lastStatus() : "켜면 고른 앱 소리를 이어폰으로 보내요.";
        if (status.isEmpty()) status = "준비 중이에요";
        TextView st = Ui.text(this, status, 16, on ? Ui.statusColor(prefs.statusKind()) : Ui.SUB, on);
        st.setPadding(0, Ui.dp(this, 14), 0, 0);
        c.addView(st);

        if (on) {
            String late = lateConnectText();
            if (late != null) {
                TextView lt = Ui.text(this, late, 13, Ui.SUB, false);
                lt.setPadding(0, Ui.dp(this, 8), 0, 0);
                c.addView(lt);
            }
        }

        // 꼭 해야 하는 것만 여기 보여 줌
        PowerManager pm = getSystemService(PowerManager.class);
        if (!pm.isIgnoringBatteryOptimizations(getPackageName())) {
            LinearLayout w = Ui.box(this, "배터리 절약 때문에 앱이 멈출 수 있어요.", Ui.WARN_SOFT, Ui.WARN);
            Button b = Ui.button(this, "꺼지지 않게 하기", true);
            b.setOnClickListener(v -> openBatterySettings());
            w.addView(b);
            c.addView(w);
        }
        if (prefs.way() == Prefs.WAY_HELPER && !prefs.paired()) {
            LinearLayout w = Ui.box(this, "이 폰은 처음 한 번 무선 디버깅 설정이 필요해요. 3분이면 끝나고, "
                    + "그다음부터는 재부팅해도 알아서 켜져요.", Ui.WARN_SOFT, Ui.WARN);
            Button b = Ui.button(this, "설정하기", true);
            b.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)));
            w.addView(b);
            c.addView(w);
        } else if (prefs.way() == Prefs.WAY_HELPER && prefs.paired()
                && !com.feather.earphone.adb.AdbActions.usbDebuggingOn(this)) {
            boolean blocked = com.feather.earphone.adb.AdbActions.debuggingBlocked(this);
            LinearLayout w = Ui.box(this, "USB 디버깅이 꺼져 있어서 권한 서버가 멈췄어요. 이대로면 오토 연결 뒤에 "
                    + "이어폰을 꽂아도 자동으로 안 바뀌어요.\n\n"
                    + (blocked ? "삼성 '보안 위험 자동 차단'이 막고 있어요. ① 자동 차단을 끄고 ② USB 디버깅을 켜 주세요."
                            : "개발자 옵션에서 USB 디버깅이 회색으로 막혀 있으면 삼성 '보안 위험 자동 차단'이 켜진 거예요. "
                                    + "① 자동 차단을 끄고 ② USB 디버깅을 켜 주세요.")
                    + "\n\n오토 연결 전에(집에서) 해 두면 그 운전부터 바로 돼요.", Ui.WARN_SOFT, Ui.WARN);
            Button sec = Ui.button(this, "① 보안 위험 자동 차단 끄러 가기", blocked);
            sec.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                }
            });
            w.addView(sec);
            Button b = Ui.button(this, "② USB 디버깅 켜기", !blocked);
            b.setOnClickListener(v -> {
                prefs.setKeepUsbDebugging(true);
                if (com.feather.earphone.adb.AdbActions.canWriteSecureSettings(this)) {
                    com.feather.earphone.adb.AdbActions.setUsbDebugging(this, true);
                }
                root.postDelayed(() -> {
                    // 앱이 못 켰거나 막혀서 안 켜졌으면 개발자 옵션을 열어 직접 켜게 함 (막혀 있으면 이유도 거기 보임)
                    if (!com.feather.earphone.adb.AdbActions.usbDebuggingOn(this)) {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
                    }
                    render();
                }, 900);
            });
            w.addView(b);
            c.addView(w);
        } else if (prefs.way() == Prefs.WAY_DIRECT && !prefs.paired()
                && (slotKinds(prefs.probedSlots()) != null || android.os.Build.VERSION.SDK_INT >= 35)) {
            String what = slotKinds(prefs.probedSlots()) != null ? slotKinds(prefs.probedSlots()) : "이어폰";
            LinearLayout w = Ui.box(this, "무선 디버깅을 한 번 설정해 두면 오토가 먼저 연결된 뒤에 "
                    + what + "을 꽂아도 바로 바뀌게 할 수 있어요. (선택)", Ui.ACCENT_SOFT, Ui.ACCENT);
            Button b = Ui.button(this, "무선 디버깅 설정하기", false);
            b.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)));
            w.addView(b);
            c.addView(w);
        }

        if (helperReady() && !prefs.lateTest().startsWith("ok")) {
            LinearLayout w = Ui.box(this, "오토가 연결된 상태에서 C타입 이어폰을 뺐다 꽂아도 자동으로 바뀌게, "
                    + "차 없이 폰에서 1분 만에 설정하고 확인해요.", Ui.ACCENT_SOFT, Ui.ACCENT);
            Button b = Ui.button(this, "이어폰 연결 설정", true);
            b.setOnClickListener(v -> startActivity(new Intent(this, EarphoneTestActivity.class)));
            w.addView(b);
            c.addView(w);
        }

        Button tone = Ui.button(this, "확인 소리 들어 보기", false);
        tone.setOnClickListener(v -> {
            if (!prefs.enabled()) {
                prefs.setEnabled(true);
                RouterService.refresh(this);
                root.postDelayed(() -> RouterService.playTone(this), 1500);
                root.postDelayed(this::render, 700);
            } else {
                RouterService.playTone(this);
            }
            Ui.toast(this, "이어폰에서 '도-미-솔'이 들리면 정상이에요");
        });
        c.addView(tone);
        return c;
    }

    /** 대기 규칙 종류 목록을 'C타입 이어폰·블루투스 이어폰' 같은 말로 바꿈 (없으면 null) */
    static String slotKinds(String caps) {
        if (caps == null || caps.isEmpty() || caps.equals("-") || caps.equals("unsupported")) return null;
        boolean usb = false, jack = false, bt = false;
        for (String t : caps.split(",")) {
            try {
                int type = Integer.parseInt(t.trim());
                if (DevicePicker.isUsb(type)) usb = true;
                else if (DevicePicker.isWired(type)) jack = true;
                if (DevicePicker.isBluetooth(type)) bt = true;
            } catch (NumberFormatException ignored) {
            }
        }
        List<String> parts = new java.util.ArrayList<>();
        if (usb) parts.add("C타입 이어폰");
        if (jack) parts.add("3.5mm 이어폰");
        if (bt) parts.add("블루투스 이어폰");
        return parts.isEmpty() ? null : String.join("·", parts);
    }

    /** 이번 실행에서 연결 설정을 이미 자동으로 띄웠는지 (닫으면 다시 안 띄움) */
    private static boolean autoGuideShown;
    private final android.media.AudioDeviceCallback plugCallback = new android.media.AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
            maybeAutoGuide();
        }
    };

    /**
     * C타입 이어폰이 꽂혀 있는데 아직 연결 설정을 안 했으면 바로 시작함
     * ("지금 C타입 이어폰이 연결돼 있어요. 연결 설정을 시작할게요").
     */
    private void maybeAutoGuide() {
        if (autoGuideShown || android.os.Build.VERSION.SDK_INT < 35 || !prefs.lateTest().isEmpty()) return;
        AudioDeviceInfo d = DevicePicker.pick(getSystemService(AudioManager.class)
                .getDevices(AudioManager.GET_DEVICES_OUTPUTS), DevicePicker.MODE_AUTO, prefs.excludedBt());
        if (d == null || !DevicePicker.isUsb(d.getType())) return;
        autoGuideShown = true;
        startActivity(new Intent(this, EarphoneTestActivity.class));
    }

    private boolean helperReady() {
        return prefs.way() == Prefs.WAY_HELPER && prefs.paired() && android.os.Build.VERSION.SDK_INT >= 35;
    }

    private String lateConnectText() {
        String lt = prefs.lateTest();
        if (lt.startsWith("ok")) return "연결 설정 완료: 오토가 연결돼 있어도 C타입 이어폰을 뺐다 꽂으면 자동으로 바뀌어요.";
        if (lt.startsWith("fail")) return "연결 설정 결과: 이 폰은 오토 연결 뒤에 꽂으면 안 바뀌어요. 이어폰을 오토보다 먼저 꽂아 주세요.";
        String kinds = prefs.way() == Prefs.WAY_HELPER ? slotKinds(prefs.helperSlots()) : null;
        if (kinds != null) return "오토가 먼저 연결돼 있어도 " + kinds + "을 연결하면 바로 바뀌어요. (연결 설정 전)";
        return "이어폰을 먼저 연결하고 오토를 연결하는 순서가 가장 확실해요.";
    }

    // ── 이어폰으로 보낼 앱 ──
    private View appsCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.text(this, "이어폰으로 보낼 앱", 17, Ui.TEXT, true));
        PackageManager pm = getPackageManager();
        List<String> targets = prefs.targets();
        int shown = 0;
        for (String pkg : targets) {
            String label;
            Drawable icon;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                icon = pm.getApplicationIcon(ai);
                label = pm.getApplicationLabel(ai).toString();
            } catch (PackageManager.NameNotFoundException e) {
                continue; // 지워진 앱은 안 보임
            }
            shown++;
            LinearLayout r = Ui.row(this);
            r.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 2));
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(icon);
            int s = Ui.dp(this, 36);
            r.addView(iv, new LinearLayout.LayoutParams(s, s));
            TextView name = Ui.text(this, label, 16, Ui.TEXT, false);
            name.setPadding(Ui.dp(this, 12), 0, 0, 0);
            r.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView x = Ui.text(this, "빼기", 14, Ui.SUB, true);
            x.setBackground(Ui.round(Ui.GRAY_SOFT, Ui.dp(this, 10)));
            x.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
            x.setOnClickListener(v -> {
                List<String> t = prefs.targets();
                t.remove(pkg);
                prefs.setTargets(t);
                if (prefs.enabled()) RouterService.refresh(this);
                render();
            });
            r.addView(x);
            c.addView(r);
        }
        if (shown == 0) {
            TextView e = Ui.text(this, "아직 고른 앱이 없어요. 아래에서 골라 주세요.", 15, Ui.WARN, false);
            e.setPadding(0, Ui.dp(this, 8), 0, 0);
            c.addView(e);
        }
        Button add = Ui.button(this, shown == 0 ? "앱 고르기" : "+ 앱 추가", shown == 0);
        add.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
        c.addView(add);
        return c;
    }

    // ── 자세한 설정 (접어 둠) ──
    private View advancedCard() {
        LinearLayout c = Ui.card(this);
        LinearLayout head = Ui.row(this);
        head.addView(Ui.text(this, "자세한 설정", 17, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.addView(Ui.text(this, advancedOpen ? "접기 ▲" : "펼치기 ▼", 14, Ui.SUB, true));
        head.setOnClickListener(v -> {
            advancedOpen = !advancedOpen;
            render();
        });
        c.addView(head);
        if (!advancedOpen) return c;

        // 보낼 이어폰
        c.addView(section("보낼 이어폰"));
        AudioManager am = getSystemService(AudioManager.class);
        AudioDeviceInfo[] outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        AudioDeviceInfo now = DevicePicker.pick(outs, prefs.deviceMode(), prefs.excludedBt());
        TextView cur = Ui.text(this, "지금 연결된 이어폰: " + DevicePicker.label(now), 14, now == null ? Ui.SUB : Ui.OK, true);
        cur.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        c.addView(cur);
        RadioGroup g = new RadioGroup(this);
        String[] labels = {"자동 (유선 먼저, 없으면 블루투스)", "유선 이어폰만", "블루투스 이어폰만"};
        int[] modes = {DevicePicker.MODE_AUTO, DevicePicker.MODE_WIRED_ONLY, DevicePicker.MODE_BT_ONLY};
        for (int i = 0; i < labels.length; i++) {
            RadioButton rb = radio(labels[i]);
            final int mode = modes[i];
            g.addView(rb);
            if (prefs.deviceMode() == mode) rb.setChecked(true);
            rb.setOnCheckedChangeListener((b, checked) -> {
                if (!checked) return;
                prefs.setDeviceMode(mode);
                if (prefs.enabled()) RouterService.refresh(this);
                root.postDelayed(this::render, 300);
            });
        }
        c.addView(g);

        // 연결된 블루투스 기기: 차량 블루투스처럼 이어폰이 아닌 기기는 빼 둘 수 있게
        Set<String> excluded = prefs.excludedBt();
        boolean header = false;
        Set<String> listed = new java.util.HashSet<>();
        for (AudioDeviceInfo d : outs) {
            if (!DevicePicker.isBluetooth(d.getType())) continue;
            String id = DevicePicker.btId(d);
            if (!listed.add(id)) continue;
            if (!header) {
                TextView h = Ui.text(this, "연결된 블루투스 기기 — 이어폰으로 쓸 기기만 체크해요. "
                        + "차량 블루투스는 처음 연결될 때 자동으로 빼 둬요.", 13, Ui.SUB, false);
                h.setPadding(0, Ui.dp(this, 10), 0, 0);
                c.addView(h);
                header = true;
            }
            CheckBox cb = new CheckBox(this);
            cb.setText(String.valueOf(d.getProductName()));
            cb.setTypeface(Ui.regular(this));
            cb.setTextColor(Ui.TEXT);
            cb.setChecked(!DevicePicker.isExcluded(d, excluded));
            cb.setOnCheckedChangeListener((b, checked) -> {
                Set<String> ex = prefs.excludedBt();
                // 예전 버전에서 전체 주소로 저장한 값도 같이 정리
                ex.removeIf(e -> e.equals(id) || (e.length() >= 5 && !e.startsWith("n_")
                        && e.substring(e.length() - 5).equalsIgnoreCase(id)));
                if (!checked) ex.add(id);
                prefs.setExcludedBt(ex);
                if (prefs.enabled()) RouterService.refresh(this);
            });
            c.addView(cb);
        }

        // 동작 방식
        c.addView(section("동작 방식"));
        RadioGroup wg = new RadioGroup(this);
        String[] wl = {"자동 선택", "기본 (추가 설정 없음)", "무선 디버깅 권한 서버"};
        int[] ways = {Prefs.WAY_UNKNOWN, Prefs.WAY_DIRECT, Prefs.WAY_HELPER};
        for (int i = 0; i < wl.length; i++) {
            RadioButton rb = radio(wl[i]);
            final int way = ways[i];
            wg.addView(rb);
            if (prefs.way() == way) rb.setChecked(true);
            rb.setOnCheckedChangeListener((b, checked) -> {
                if (!checked) return;
                prefs.setWay(way);
                if (way == Prefs.WAY_HELPER && !prefs.paired()) {
                    startActivity(new Intent(this, SetupActivity.class));
                }
                if (prefs.enabled()) RouterService.refresh(this);
                root.postDelayed(this::render, 700);
            });
        }
        c.addView(wg);
        TextView wd = Ui.text(this, wayText(), 13, Ui.SUB, false);
        wd.setPadding(0, Ui.dp(this, 2), 0, 0);
        c.addView(wd);

        // 기타
        c.addView(section("기타"));
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        r.addView(Ui.text(this, "재부팅 후 자동으로 켜기", 15, Ui.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch boot = new Switch(this);
        boot.setChecked(prefs.startOnBoot());
        boot.setOnCheckedChangeListener((b, on) -> prefs.setStartOnBoot(on));
        r.addView(boot);
        c.addView(r);

        LinearLayout rr = Ui.row(this);
        rr.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        rr.addView(Ui.text(this, "이어폰을 빼면 차에서 이어서 재생", 15, Ui.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch resume = new Switch(this);
        resume.setChecked(prefs.resumeOnUnplug());
        resume.setOnCheckedChangeListener((b, on) -> prefs.setResumeOnUnplug(on));
        rr.addView(resume);
        c.addView(rr);

        Button battery = Ui.button(this, "배터리 사용 설정", false);
        battery.setOnClickListener(v -> openBatterySettings());
        c.addView(battery);
        Button setup = Ui.button(this, "무선 디버깅 설정", false);
        setup.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)));
        c.addView(setup);
        Button check = Ui.button(this, "이어폰 연결 설정", false);
        check.setOnClickListener(v -> startActivity(new Intent(this, EarphoneTestActivity.class)));
        c.addView(check);
        Button guide = Ui.button(this, "처음 설정 다시 보기", false);
        guide.setOnClickListener(v -> startActivity(new Intent(this, OnboardingActivity.class)));
        c.addView(guide);

        String ver;
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            ver = "?";
        }
        TextView v = Ui.text(this, "버전 " + ver + " · 글꼴 Pretendard (OFL)", 12, Ui.SUB, false);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, Ui.dp(this, 16), 0, 0);
        c.addView(v);
        return c;
    }

    private String wayText() {
        switch (prefs.way()) {
            case Prefs.WAY_DIRECT:
                return "지금: 기본 방식 (이어폰을 오토보다 먼저 연결)";
            case Prefs.WAY_HELPER:
                return prefs.paired() ? "지금: 무선 디버깅 권한 서버 (재부팅 후 와이파이에서 자동 실행)"
                        : "지금: 무선 디버깅 권한 서버 (설정 필요)";
            default:
                return "켜면 이 폰에 맞는 방식을 자동으로 골라요";
        }
    }

    private TextView section(String s) {
        TextView t = Ui.text(this, s, 15, Ui.TEXT, true);
        t.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 2));
        return t;
    }

    private RadioButton radio(String label) {
        RadioButton rb = new RadioButton(this);
        rb.setText(label);
        rb.setTypeface(Ui.regular(this));
        rb.setTextSize(15);
        rb.setTextColor(Ui.TEXT);
        rb.setId(View.generateViewId());
        return rb;
    }

    private void openBatterySettings() {
        PowerManager pm = getSystemService(PowerManager.class);
        try {
            if (!pm.isIgnoringBatteryOptimizations(getPackageName())) {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } else {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            }
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }
}
