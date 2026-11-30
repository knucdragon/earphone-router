package com.feather.earphone;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.feather.earphone.core.PolicyRouter;
import com.feather.earphone.core.Prefs;
import com.feather.earphone.core.SlotRouter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 처음 설정 안내. 한 화면에 한 가지만 묻고, 이미 된 단계는 건너뜀.
 * 환영 → 알림 → 배터리 → 앱 고르기 → 이 폰 확인 → 끝
 */
public class OnboardingActivity extends Activity {
    static final String EXTRA_PAGE = "page";
    /** 자동 테스트 화면 캡처용: 이미 된 단계도 보여 줌 */
    static final String EXTRA_PREVIEW = "preview";

    static final String WELCOME = "welcome";
    static final String NOTIFY = "notify";
    static final String BATTERY = "battery";
    static final String APPS = "apps";
    static final String CHECK = "check";
    static final String DONE = "done";

    static final String DEV_NOTE = "참고: 개발자 옵션과 USB 디버깅을 켜 둔 채로 써야 해요(앱이 알아서 켜요). "
            + "일부 은행·증권 앱은 이게 켜져 있으면 실행을 막을 수 있어요.";

    private Prefs prefs;
    private final List<String> pages = new ArrayList<>();
    private int index;
    private LinearLayout progress;
    private LinearLayout content;
    private LinearLayout bottom;
    private ScrollView scroll;

    /** 이 폰 확인 결과: null 확인 중 */
    private Boolean directOk;
    private String slots;
    private boolean checking;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        Ui.edgeToEdgeColors(this);
        getWindow().setStatusBarColor(Ui.CARD);
        getWindow().setNavigationBarColor(Ui.CARD);
        if (!prefs.targetsInitialized()) {
            // 스포티파이·넷플릭스가 깔려 있으면 미리 골라 둠
            List<String> init = new ArrayList<>();
            for (String p : new String[]{"com.spotify.music", "com.netflix.mediaclient"}) {
                if (installed(p)) init.add(p);
            }
            prefs.setTargets(init);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.CARD);
        root.setFitsSystemWindows(true);

        progress = Ui.row(this);
        int side = Ui.dp(this, 24);
        progress.setPadding(side, Ui.dp(this, 16), side, 0);
        root.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(side, Ui.dp(this, 36), side, Ui.dp(this, 24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(side, Ui.dp(this, 4), side, Ui.dp(this, 16));
        root.addView(bottom, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        setup(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        setup(intent);
    }

    private void setup(Intent intent) {
        boolean preview = intent.getBooleanExtra(EXTRA_PREVIEW, false);
        pages.clear();
        pages.add(WELCOME);
        if (preview || needsNotification()) pages.add(NOTIFY);
        if (preview || !ignoringBattery()) pages.add(BATTERY);
        pages.add(APPS);
        pages.add(CHECK);
        pages.add(DONE);
        String start = intent.getStringExtra(EXTRA_PAGE);
        index = start == null ? 0 : Math.max(0, pages.indexOf(start));
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 설정 화면에 다녀온 뒤: 이미 된 단계면 자동으로 다음으로
        String page = current();
        if (NOTIFY.equals(page) && !needsNotification() && !getIntent().getBooleanExtra(EXTRA_PREVIEW, false)) {
            next();
        } else if (BATTERY.equals(page) && ignoringBattery()
                && !getIntent().getBooleanExtra(EXTRA_PREVIEW, false)) {
            next();
        } else {
            render();
        }
    }

    @Override
    public void onBackPressed() {
        if (index > 0) {
            index--;
            render();
        } else {
            super.onBackPressed();
        }
    }

    private String current() {
        return pages.isEmpty() ? WELCOME : pages.get(Math.min(index, pages.size() - 1));
    }

    private void next() {
        if (index < pages.size() - 1) index++;
        render();
    }

    private boolean needsNotification() {
        return Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
    }

    private boolean ignoringBattery() {
        PowerManager pm = getSystemService(PowerManager.class);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private boolean installed(String pkg) {
        try {
            getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    // ── 화면 그리기 ──

    private void render() {
        drawProgress();
        content.removeAllViews();
        bottom.removeAllViews();
        scroll.scrollTo(0, 0);
        switch (current()) {
            case WELCOME:
                welcome();
                break;
            case NOTIFY:
                notifyPage();
                break;
            case BATTERY:
                batteryPage();
                break;
            case APPS:
                appsPage();
                break;
            case CHECK:
                checkPage();
                break;
            default:
                donePage();
        }
    }

    private void drawProgress() {
        progress.removeAllViews();
        for (int i = 0; i < pages.size(); i++) {
            View seg = new View(this);
            seg.setBackground(Ui.round(i <= index ? Ui.ACCENT : Ui.LINE, Ui.dp(this, 2)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 4), 1);
            if (i > 0) lp.leftMargin = Ui.dp(this, 6);
            progress.addView(seg, lp);
        }
    }

    private void title(String t, String d) {
        content.addView(Ui.text(this, t, 26, Ui.TEXT, true));
        if (d != null) {
            TextView dv = Ui.text(this, d, 16, Ui.SUB, false);
            dv.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 24));
            content.addView(dv);
        }
    }

    private Button primary(String text, View.OnClickListener l) {
        Button b = Ui.button(this, text, true);
        b.setOnClickListener(l);
        ((LinearLayout.LayoutParams) b.getLayoutParams()).topMargin = Ui.dp(this, 8);
        bottom.addView(b);
        return b;
    }

    private void secondary(String text, View.OnClickListener l) {
        Button b = Ui.textButton(this, text);
        b.setOnClickListener(l);
        bottom.addView(b);
    }

    private View hero(int drawable, int bg, int tint) {
        View v = Ui.badge(this, drawable, bg, tint, 72);
        ((LinearLayout.LayoutParams) v.getLayoutParams()).bottomMargin = Ui.dp(this, 24);
        return v;
    }

    private void welcome() {
        content.addView(hero(R.drawable.ic_stat_earphone, Ui.ACCENT_SOFT, Ui.ACCENT));
        title("차에서도 음악은\n내 이어폰으로",
                "안드로이드 오토를 쓰는 동안 고른 앱 소리만 폰에 연결한 이어폰으로 보내요.");
        LinearLayout card = routeCard();
        card.addView(Ui.infoRow(this, R.drawable.ic_car, Ui.GRAY_SOFT, Ui.SUB,
                "차 스피커", "내비 안내 · 전화 · 다른 앱"));
        card.addView(Ui.infoRow(this, R.drawable.ic_stat_earphone, Ui.ACCENT_SOFT, Ui.ACCENT,
                "내 이어폰", "고른 앱 (예: 스포티파이, 넷플릭스)"));
        content.addView(card);
        content.addView(Ui.box(this, "이어폰이 연결돼 있지 않으면 고른 앱 소리도 그대로 차로 나와요.",
                Ui.GRAY_SOFT, Ui.SUB));
        primary("시작하기", v -> next());
    }

    private LinearLayout routeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.BG, Ui.dp(this, 20)));
        int p = Ui.dp(this, 16);
        card.setPadding(p, Ui.dp(this, 8), p, Ui.dp(this, 8));
        return card;
    }

    private void notifyPage() {
        content.addView(hero(R.drawable.ic_bell, Ui.ACCENT_SOFT, Ui.ACCENT));
        title("알림을 허용해 주세요",
                "지금 소리가 어디로 나가는지 알림에 보여 드려요. 알림에서 바로 끄거나 확인 소리를 낼 수도 있어요.");
        if (!needsNotification()) {
            content.addView(Ui.box(this, "이미 허용돼 있어요", Ui.OK_SOFT, Ui.OK));
            primary("다음", v -> next());
            return;
        }
        primary("알림 허용하기", v -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1));
        secondary("나중에 할게요", v -> next());
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 1 && NOTIFY.equals(current())) next();
    }

    private void batteryPage() {
        content.addView(hero(R.drawable.ic_battery, Ui.OK_SOFT, Ui.OK));
        title("앱이 꺼지지 않게\n해 주세요",
                "폰이 배터리를 아끼려고 이 앱을 멈추면 이어폰으로 보내기도 멈춰요. 다음 창에서 '허용'을 눌러 주세요.");
        if (Build.MANUFACTURER.equalsIgnoreCase("samsung")) {
            content.addView(Ui.box(this, "삼성 폰은 설정 → 배터리 → 백그라운드 사용 제한 → '절전 예외 앱'에도 "
                    + "깃털 이어폰을 넣어 두면 더 확실해요.", Ui.GRAY_SOFT, Ui.SUB));
        }
        if (ignoringBattery()) {
            content.addView(Ui.box(this, "이미 허용돼 있어요", Ui.OK_SOFT, Ui.OK));
            primary("다음", v -> next());
            return;
        }
        primary("허용하러 가기", v -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        });
        secondary("나중에 할게요", v -> next());
    }

    private void appsPage() {
        title("어떤 앱 소리를\n이어폰으로 들을까요?", "고른 앱만 이어폰으로 가요. 나중에 언제든 바꿀 수 있어요.");
        Set<String> selected = new LinkedHashSet<>(prefs.targets());
        // 깔려 있는 추천 앱 + 이미 고른 앱
        Set<String> shown = new LinkedHashSet<>();
        for (String p : selected) if (installed(p)) shown.add(p);
        for (String p : Prefs.SUGGESTED) if (installed(p)) shown.add(p);
        PackageManager pm = getPackageManager();
        if (shown.isEmpty()) {
            content.addView(Ui.box(this, "이 폰에 깔린 음악·영상 앱을 찾지 못했어요. 아래 '다른 앱 더 찾기'에서 골라 주세요.",
                    Ui.GRAY_SOFT, Ui.SUB));
        }
        for (String pkg : shown) {
            String label;
            android.graphics.drawable.Drawable icon;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                label = pm.getApplicationLabel(ai).toString();
                icon = pm.getApplicationIcon(ai);
            } catch (PackageManager.NameNotFoundException e) {
                continue;
            }
            content.addView(appRow(label, icon, selected.contains(pkg), on -> {
                List<String> t = prefs.targets();
                if (on) {
                    if (!t.contains(pkg)) t.add(pkg);
                } else {
                    t.remove(pkg);
                }
                prefs.setTargets(t);
                render();
            }));
        }
        Button more = Ui.button(this, "+ 다른 앱 더 찾기", false);
        more.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
        content.addView(more);

        int n = 0;
        for (String p : prefs.targets()) if (installed(p)) n++;
        Button go = primary(n == 0 ? "앱을 하나 이상 골라 주세요" : n + "개 앱으로 다음", v -> next());
        go.setEnabled(n > 0);
        go.setAlpha(n > 0 ? 1f : 0.4f);
        if (n == 0) secondary("나중에 고를게요", v -> next());
    }

    interface Toggle {
        void on(boolean checked);
    }

    private View appRow(String label, android.graphics.drawable.Drawable icon, boolean checked, Toggle t) {
        LinearLayout r = Ui.row(this);
        int p = Ui.dp(this, 14);
        r.setPadding(p, p, p, p);
        r.setBackground(Ui.round(checked ? Ui.ACCENT_SOFT : Ui.BG, Ui.dp(this, 16)));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(icon);
        int s = Ui.dp(this, 40);
        r.addView(iv, new LinearLayout.LayoutParams(s, s));
        TextView name = Ui.text(this, label, 17, Ui.TEXT, true);
        name.setPadding(Ui.dp(this, 14), 0, 0, 0);
        r.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.addView(checked ? Ui.badge(this, R.drawable.ic_check, Ui.ACCENT, 0xFFFFFFFF, 28)
                : Ui.badge(this, R.drawable.ic_check, Ui.LINE, 0xFFFFFFFF, 28));
        r.setOnClickListener(v -> t.on(!checked));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 8);
        r.setLayoutParams(lp);
        return r;
    }

    private void checkPage() {
        if (prefs.paired() && prefs.way() == Prefs.WAY_HELPER) {
            content.addView(hero(R.drawable.ic_shield, Ui.OK_SOFT, Ui.OK));
            title("설정까지 모두 끝났어요",
                    "무선 디버깅 설정이 돼 있어요. 오토가 먼저 연결된 뒤에 이어폰을 연결해도 이어폰으로 바뀌어요.");
            primary("다음", v -> next());
            return;
        }
        if (directOk == null) {
            content.addView(hero(R.drawable.ic_shield, Ui.ACCENT_SOFT, Ui.ACCENT));
            title("이 폰에서 되는지\n확인하고 있어요", "잠깐이면 돼요.");
            ProgressBar pb = new ProgressBar(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            content.addView(pb, lp);
            startCheck();
            return;
        }
        String kinds = MainActivity.slotKinds(slots);
        // 안드로이드 15 이상은 무선 디버깅으로 '오토 뒤에 꽂아도 바뀌기'가 될 수 있음 (실제 되는지는 설정 후 점검)
        boolean offer = kinds != null || Build.VERSION.SDK_INT >= 35;
        String what = kinds != null ? kinds : "이어폰";
        if (directOk) {
            content.addView(hero(R.drawable.ic_check, Ui.OK_SOFT, Ui.OK));
            title("이 폰은 바로 쓸 수 있어요", null);
            TextView d = Ui.text(this, "추가 설정 없이 지금 바로 동작해요.", 16, Ui.SUB, false);
            d.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 8));
            content.addView(d);
            if (offer) {
                LinearLayout box = Ui.box(this, null, Ui.ACCENT_SOFT, Ui.ACCENT);
                box.addView(Ui.text(this, "한 가지 더 해 두면 편해요 (선택)", 16, Ui.ACCENT, true));
                TextView t = Ui.text(this, "지금 방식은 이어폰을 오토보다 먼저 연결해야 해요. 무선 디버깅을 한 번 설정해 두면 "
                        + "오토가 먼저 연결된 뒤에 " + what + "을 꽂아도 바로 이어폰으로 바뀌게 할 수 있어요. "
                        + "설정이 끝나면 차 없이 폰에서 되는지 바로 점검해요. 3분쯤 걸려요.",
                        14, Ui.TEXT, false);
                t.setPadding(0, Ui.dp(this, 6), 0, 0);
                box.addView(t);
                content.addView(box);
                content.addView(Ui.box(this, DEV_NOTE, Ui.GRAY_SOFT, Ui.SUB));
                primary("무선 디버깅 설정하기", v -> startActivity(new Intent(this, SetupActivity.class)));
                secondary("나중에 할게요", v -> next());
            } else {
                content.addView(Ui.box(this, "이어폰을 먼저 연결하고 안드로이드 오토를 연결하는 순서가 가장 확실해요. "
                        + "오토가 먼저 연결됐다면 오토 연결을 한 번 끊었다 다시 연결하면 이어폰으로 바뀌어요.",
                        Ui.GRAY_SOFT, Ui.SUB));
                primary("다음", v -> next());
            }
        } else {
            content.addView(hero(R.drawable.ic_shield, Ui.WARN_SOFT, Ui.WARN));
            title("이 폰은 처음 한 번\n설정이 필요해요",
                    "이 폰은 다른 앱 소리 길을 바꾸려면 시스템 권한이 있어야 해요. 무선 디버깅으로 처음 한 번만 설정하면 "
                            + "그다음부터는 재부팅해도 알아서 켜져요.");
            content.addView(Ui.box(this, DEV_NOTE, Ui.GRAY_SOFT, Ui.SUB));
            primary("설정하기 (3분)", v -> startActivity(new Intent(this, SetupActivity.class)));
            secondary("나중에 할게요", v -> next());
        }
    }

    private void startCheck() {
        if (checking) return;
        checking = true;
        new Thread(() -> {
            boolean ok = PolicyRouter.probeDirect(this);
            String cap = "";
            if (ok && SlotRouter.supported()) {
                Set<Integer> present = new HashSet<>();
                for (AudioDeviceInfo d : getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                    present.add(d.getType());
                }
                cap = SlotRouter.probe(present);
                prefs.setProbedSlots(cap);
            }
            prefs.setDirectOk(ok);
            if (!(prefs.paired() && prefs.way() == Prefs.WAY_HELPER)) {
                prefs.setWay(ok ? Prefs.WAY_DIRECT : Prefs.WAY_HELPER);
            }
            final String c = cap;
            try {
                Thread.sleep(700); // 확인 화면이 너무 빨리 지나가지 않게
            } catch (InterruptedException ignored) {
            }
            runOnUiThread(() -> {
                directOk = ok;
                slots = c;
                checking = false;
                if (CHECK.equals(current())) render();
            });
        }, "onboarding-check").start();
    }

    private void donePage() {
        content.addView(hero(R.drawable.ic_music, Ui.ACCENT_SOFT, Ui.ACCENT));
        title("준비 끝!", "이제 이렇게 쓰면 돼요.");
        content.addView(Ui.numbered(this, 1, "이어폰을 폰에 연결해요", "블루투스 이어폰이나 C타입 유선 이어폰"));
        content.addView(Ui.numbered(this, 2, "차에서 안드로이드 오토를 연결해요", null));
        content.addView(Ui.numbered(this, 3, "고른 앱을 틀면 이어폰으로 나와요", "내비 안내와 전화는 그대로 차에서 나와요"));
        content.addView(Ui.box(this, "이어폰을 빼면 고른 앱 소리도 자동으로 차로 나와요. 다시 연결하면 이어폰으로 돌아가요.",
                Ui.GRAY_SOFT, Ui.SUB));
        Button tone = Ui.button(this, "확인 소리 들어 보기", false);
        tone.setOnClickListener(v -> {
            prefs.setEnabled(true);
            RouterService.refresh(this);
            v.postDelayed(() -> RouterService.playTone(this), 1200);
            Ui.toast(this, "이어폰에서 '도-미-솔'이 들리면 정상이에요");
        });
        content.addView(tone);
        primary("시작하기", v -> finishOnboarding());
    }

    private void finishOnboarding() {
        prefs.setOnboarded(true);
        prefs.setEnabled(true);
        RouterService.refresh(this);
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }
}
