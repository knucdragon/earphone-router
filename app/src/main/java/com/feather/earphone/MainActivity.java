package com.feather.earphone;

import android.Manifest;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {
    private Prefs prefs;
    private LinearLayout root;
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
        Ui.edgeToEdgeColors(this);
        if (!prefs.targetsInitialized()) {
            // 처음엔 스포티파이·넷플릭스가 깔려 있으면 미리 넣어 둠
            List<String> init = new ArrayList<>();
            for (String p : new String[]{"com.spotify.music", "com.netflix.mediaclient"}) {
                if (installed(p)) init.add(p);
            }
            prefs.setTargets(init);
        }
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFitsSystemWindows(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        root.setPadding(p, Ui.dp(this, 20), p, Ui.dp(this, 32));
        sv.addView(root);
        setContentView(sv);
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        registerReceiver(statusReceiver, new IntentFilter(RouterService.STATUS_CHANGED), RECEIVER_NOT_EXPORTED);
        render();
    }

    @Override
    protected void onPause() {
        unregisterReceiver(statusReceiver);
        super.onPause();
    }

    private boolean installed(String pkg) {
        try {
            getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void render() {
        root.removeAllViews();
        root.addView(Ui.text(this, "깃털 이어폰", 26, Ui.TEXT, true));
        TextView sub = Ui.text(this, "안드로이드 오토 소리는 차로, 고른 앱 소리는 내 이어폰으로", 14, Ui.SUB, false);
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 16));
        root.addView(sub);
        root.addView(statusCard());
        root.addView(appsCard());
        root.addView(earphoneCard());
        root.addView(testCard());
        root.addView(settingsCard());
    }

    // ── 1. 켜기/끄기와 지금 상태 ──
    private View statusCard() {
        LinearLayout c = Ui.card(this);
        LinearLayout r = Ui.row(this);
        TextView t = Ui.text(this, "이어폰 우선", 20, Ui.TEXT, true);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch sw = new Switch(this);
        sw.setChecked(prefs.enabled());
        sw.setOnCheckedChangeListener((b, on) -> {
            prefs.setEnabled(on);
            if (on && prefs.way() == Prefs.WAY_HELPER && !prefs.paired()) {
                startActivity(new Intent(this, SetupActivity.class));
            }
            RouterService.refresh(this);
            root.postDelayed(this::render, 600);
        });
        r.addView(sw);
        c.addView(r);

        String status = prefs.enabled() ? prefs.lastStatus() : "꺼져 있어요. 켜면 고른 앱 소리를 이어폰으로 보내요.";
        if (status.isEmpty()) status = "준비 중";
        TextView st = Ui.text(this, status, 15, prefs.enabled() ? Ui.TEXT : Ui.SUB, false);
        st.setPadding(0, Ui.dp(this, 10), 0, 0);
        c.addView(st);

        String wayText;
        switch (prefs.way()) {
            case Prefs.WAY_DIRECT:
                wayText = "동작 방식: 앱 권한만으로 동작 (추가 설정 없음)";
                break;
            case Prefs.WAY_HELPER:
                wayText = prefs.paired() ? "동작 방식: 무선 디버깅 권한 서버 (재부팅 후 자동 실행)"
                        : "동작 방식: 무선 디버깅 권한 서버 (설정 필요)";
                break;
            default:
                wayText = "동작 방식: 켜면 자동으로 확인해요";
        }
        TextView w = Ui.text(this, wayText, 13, Ui.SUB, false);
        w.setPadding(0, Ui.dp(this, 6), 0, 0);
        c.addView(w);

        // 이어폰을 오토보다 나중에 연결해도 자동 전환되는지 안내
        String late = lateConnectText();
        if (late != null) {
            TextView lt = Ui.text(this, late, 13, lateConnectOk() ? Ui.OK : Ui.SUB, lateConnectOk());
            lt.setPadding(0, Ui.dp(this, 6), 0, 0);
            c.addView(lt);
        }
        if (prefs.way() == Prefs.WAY_DIRECT && slotKinds(prefs.probedSlots()) != null) {
            LinearLayout tip = new LinearLayout(this);
            tip.setOrientation(LinearLayout.VERTICAL);
            tip.setBackground(Ui.round(Ui.ACCENT_SOFT, Ui.dp(this, 14)));
            int pp = Ui.dp(this, 14);
            tip.setPadding(pp, pp, pp, pp);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(this, 12);
            tip.setLayoutParams(tlp);
            tip.addView(Ui.text(this, "이 폰은 무선 디버깅 설정(처음 한 번)을 하면, 오토가 연결된 뒤에 "
                    + slotKinds(prefs.probedSlots()) + "을 연결해도 자동으로 이어폰으로 바뀌어요.", 14, Ui.ACCENT, false));
            android.widget.Button go = Ui.button(this, "무선 디버깅 설정하기", true);
            go.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)));
            tip.addView(go);
            c.addView(tip);
        }

        if (prefs.way() == Prefs.WAY_HELPER && !prefs.paired()) {
            LinearLayout warn = new LinearLayout(this);
            warn.setOrientation(LinearLayout.VERTICAL);
            warn.setBackground(Ui.round(Ui.WARN_SOFT, Ui.dp(this, 14)));
            int p = Ui.dp(this, 14);
            warn.setPadding(p, p, p, p);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            warn.setLayoutParams(lp);
            warn.addView(Ui.text(this, "이 폰은 처음 한 번 무선 디버깅 설정이 필요해요. 5분이면 끝나고, 그다음부터는 재부팅해도 알아서 켜져요.",
                    14, Ui.WARN, false));
            android.widget.Button go = Ui.button(this, "설정하기", true);
            go.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)));
            warn.addView(go);
            c.addView(warn);
        }
        return c;
    }

    /** 대기 규칙 종류 목록을 '유선 이어폰·블루투스 이어폰' 같은 말로 바꿈 (없으면 null) */
    private static String slotKinds(String caps) {
        if (caps == null || caps.isEmpty() || caps.equals("-") || caps.equals("unsupported")) return null;
        boolean wired = false, bt = false;
        for (String t : caps.split(",")) {
            try {
                int type = Integer.parseInt(t.trim());
                if (DevicePicker.isWired(type)) wired = true;
                if (DevicePicker.isBluetooth(type)) bt = true;
            } catch (NumberFormatException ignored) {
            }
        }
        if (wired && bt) return "유선·블루투스 이어폰";
        if (wired) return "유선 이어폰";
        if (bt) return "블루투스 이어폰";
        return null;
    }

    private boolean lateConnectOk() {
        return prefs.way() == Prefs.WAY_HELPER && slotKinds(prefs.helperSlots()) != null;
    }

    private String lateConnectText() {
        if (!prefs.enabled()) return null;
        if (lateConnectOk()) {
            return "오토 연결 뒤에 " + slotKinds(prefs.helperSlots()) + "을 연결해도 자동으로 바뀌어요";
        }
        return "이어폰은 오토보다 먼저 연결해 주세요. 순서가 바뀌면 오토를 한 번 다시 연결하면 돼요";
    }

    // ── 2. 이어폰으로 보낼 앱 ──
    private View appsCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.text(this, "이어폰으로 보낼 앱", 17, Ui.TEXT, true));
        TextView d = Ui.text(this, "여기 있는 앱 소리만 이어폰으로 가요. 내비 소리는 그대로 차로 나가요.", 13, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        c.addView(d);
        PackageManager pm = getPackageManager();
        List<String> targets = prefs.targets();
        if (targets.isEmpty()) {
            TextView e = Ui.text(this, "아직 고른 앱이 없어요", 15, Ui.SUB, false);
            e.setPadding(0, Ui.dp(this, 8), 0, 0);
            c.addView(e);
        }
        for (String pkg : targets) {
            LinearLayout r = Ui.row(this);
            r.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            ImageView icon = new ImageView(this);
            String label = pkg;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                Drawable dr = pm.getApplicationIcon(ai);
                icon.setImageDrawable(dr);
                label = pm.getApplicationLabel(ai).toString();
            } catch (PackageManager.NameNotFoundException e) {
                label = pkg + " (설치 안 됨)";
            }
            int s = Ui.dp(this, 36);
            r.addView(icon, new LinearLayout.LayoutParams(s, s));
            TextView name = Ui.text(this, label, 16, Ui.TEXT, false);
            name.setPadding(Ui.dp(this, 12), 0, 0, 0);
            r.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView x = Ui.text(this, "빼기", 14, Ui.SUB, true);
            x.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), 0, Ui.dp(this, 6));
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
        android.widget.Button add = Ui.button(this, "+ 앱 추가", false);
        add.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
        c.addView(add);
        return c;
    }

    // ── 3. 보낼 이어폰 ──
    private View earphoneCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.text(this, "보낼 이어폰", 17, Ui.TEXT, true));
        AudioManager am = getSystemService(AudioManager.class);
        AudioDeviceInfo[] outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        AudioDeviceInfo now = DevicePicker.pick(outs, prefs.deviceMode(), prefs.excludedBt());
        TextView cur = Ui.text(this, "지금 연결된 이어폰: " + DevicePicker.label(now), 14, now == null ? Ui.SUB : Ui.OK, true);
        cur.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        c.addView(cur);

        RadioGroup g = new RadioGroup(this);
        String[] labels = {"자동 (유선 이어폰 먼저, 없으면 블루투스)", "유선 이어폰만", "블루투스 이어폰만"};
        int[] modes = {DevicePicker.MODE_AUTO, DevicePicker.MODE_WIRED_ONLY, DevicePicker.MODE_BT_ONLY};
        for (int i = 0; i < labels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(labels[i]);
            rb.setTypeface(Ui.regular(this));
            rb.setTextSize(15);
            rb.setTextColor(Ui.TEXT);
            rb.setId(View.generateViewId());
            final int mode = modes[i];
            g.addView(rb);
            if (prefs.deviceMode() == mode) rb.setChecked(true);
            rb.setOnCheckedChangeListener((b, on) -> {
                if (!on) return;
                prefs.setDeviceMode(mode);
                if (prefs.enabled()) RouterService.refresh(this);
                root.postDelayed(this::render, 300);
            });
        }
        c.addView(g);

        // 연결된 블루투스 기기: 차량 블루투스처럼 이어폰이 아닌 기기는 빼 둘 수 있게
        Set<String> excluded = prefs.excludedBt();
        boolean header = false;
        for (AudioDeviceInfo d : outs) {
            if (!DevicePicker.isBluetooth(d.getType())) continue;
            if (!header) {
                TextView h = Ui.text(this, "연결된 블루투스 기기 (이어폰이 아니면 체크를 빼세요)", 13, Ui.SUB, false);
                h.setPadding(0, Ui.dp(this, 10), 0, 0);
                c.addView(h);
                header = true;
            }
            CheckBox cb = new CheckBox(this);
            cb.setText(String.valueOf(d.getProductName()));
            cb.setTypeface(Ui.regular(this));
            cb.setTextColor(Ui.TEXT);
            cb.setChecked(!excluded.contains(d.getAddress()));
            String addr = d.getAddress();
            cb.setOnCheckedChangeListener((b, on) -> {
                Set<String> ex = prefs.excludedBt();
                if (on) ex.remove(addr);
                else ex.add(addr);
                prefs.setExcludedBt(ex);
                if (prefs.enabled()) RouterService.refresh(this);
            });
            c.addView(cb);
        }
        return c;
    }

    // ── 4. 확인 소리 ──
    private View testCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.text(this, "제대로 되는지 확인", 17, Ui.TEXT, true));
        TextView d = Ui.text(this, "안드로이드 오토에 연결하고 이어폰을 꽂은 상태에서 눌러 보세요. "
                + "'도-미-솔'이 이어폰에서 들리면 정상이에요. 차 스피커에서 들리면 맨 아래 '동작 방식'을 "
                + "'무선 디버깅'으로 바꿔 보세요.", 13, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 4), 0, 0);
        c.addView(d);
        android.widget.Button b = Ui.button(this, "확인 소리 재생", false);
        b.setOnClickListener(v -> {
            if (!prefs.enabled()) {
                prefs.setEnabled(true);
                RouterService.refresh(this);
                root.postDelayed(() -> RouterService.playTone(this), 1500);
                root.postDelayed(this::render, 600);
            } else {
                RouterService.playTone(this);
            }
        });
        c.addView(b);
        return c;
    }

    // ── 5. 설정 ──
    private View settingsCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.text(this, "설정", 17, Ui.TEXT, true));

        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        r.addView(Ui.text(this, "재부팅 후 자동 시작", 15, Ui.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch boot = new Switch(this);
        boot.setChecked(prefs.startOnBoot());
        boot.setOnCheckedChangeListener((b, on) -> prefs.setStartOnBoot(on));
        r.addView(boot);
        c.addView(r);

        TextView wl = Ui.text(this, "동작 방식", 15, Ui.TEXT, false);
        wl.setPadding(0, Ui.dp(this, 12), 0, 0);
        c.addView(wl);
        RadioGroup g = new RadioGroup(this);
        String[] labels = {"자동 선택", "앱 권한만 (설정 없음)", "무선 디버깅 권한 서버"};
        int[] ways = {Prefs.WAY_UNKNOWN, Prefs.WAY_DIRECT, Prefs.WAY_HELPER};
        for (int i = 0; i < labels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(labels[i]);
            rb.setTypeface(Ui.regular(this));
            rb.setTextSize(15);
            rb.setTextColor(Ui.TEXT);
            rb.setId(View.generateViewId());
            final int way = ways[i];
            g.addView(rb);
            if (prefs.way() == way) rb.setChecked(true);
            rb.setOnCheckedChangeListener((b, on) -> {
                if (!on) return;
                prefs.setWay(way);
                if (way == Prefs.WAY_HELPER && !prefs.paired()) {
                    startActivity(new Intent(this, SetupActivity.class));
                }
                if (prefs.enabled()) RouterService.refresh(this);
                root.postDelayed(this::render, 600);
            });
        }
        c.addView(g);

        PowerManager pmr = getSystemService(PowerManager.class);
        if (!pmr.isIgnoringBatteryOptimizations(getPackageName())) {
            TextView bt = Ui.text(this, "배터리 절약 때문에 앱이 꺼지면 이어폰 우선도 멈춰요. 아래 버튼으로 예외 처리해 주세요.",
                    13, Ui.WARN, false);
            bt.setPadding(0, Ui.dp(this, 10), 0, 0);
            c.addView(bt);
            android.widget.Button b = Ui.button(this, "배터리 최적화에서 빼기", false);
            b.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            });
            c.addView(b);
        }

        android.widget.Button setup = Ui.button(this, "무선 디버깅 설정", false);
        setup.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)));
        c.addView(setup);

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
}
