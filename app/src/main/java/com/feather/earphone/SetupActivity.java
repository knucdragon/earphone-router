package com.feather.earphone;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.feather.earphone.adb.AdbActions;
import com.feather.earphone.adb.PairingService;
import com.feather.earphone.core.HelperClient;
import com.feather.earphone.core.HelperProtocol;
import com.feather.earphone.core.Prefs;

/**
 * 무선 디버깅 설정 (처음 한 번만). 단계마다 자동으로 확인해서 다 된 단계는 접고 다음 단계만 펼쳐 보여 줌.
 * 개발자 옵션 → 와이파이 → 페어링 → 권한 서버
 */
public class SetupActivity extends Activity {
    /** 이어폰 연결 설정 화면에서 왔으면 끝난 뒤 그리로 돌아감 */
    static final String EXTRA_RETURN = "return";

    private LinearLayout root;
    private Prefs prefs;
    private volatile Boolean helperUp;
    private volatile boolean starting;
    private String startError;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String lastSignature = "";
    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            checkHelper();
            ui.postDelayed(this, 2000);
        }
    };
    private final BroadcastReceiver done = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            checkHelper();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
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
    protected void onResume() {
        super.onResume();
        registerReceiver(done, new IntentFilter(PairingService.DONE), RECEIVER_NOT_EXPORTED);
        lastSignature = "";
        ui.post(poll);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(poll);
        unregisterReceiver(done);
        super.onPause();
    }

    private void checkHelper() {
        new Thread(() -> {
            int v = new HelperClient(prefs.helperToken(), prefs.helperPort()).ping();
            helperUp = v == HelperProtocol.VERSION;
            runOnUiThread(this::renderIfChanged);
        }).start();
    }

    /** 상태가 바뀐 때만 다시 그림 (2초마다 확인하므로 화면이 깜빡이지 않게) */
    private void renderIfChanged() {
        String sig = AdbActions.developerOptionsOn(this) + "|" + AdbActions.wifiConnected(this) + "|"
                + prefs.paired() + "|" + helperUp + "|" + starting + "|" + startError + "|"
                + PairingService.state + "|" + needsNotification();
        if (sig.equals(lastSignature)) return;
        lastSignature = sig;
        render();
    }

    private boolean needsNotification() {
        return Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
    }

    private static final int DEV = 0, WIFI = 1, PAIR = 2, SERVER = 3, ALL_DONE = 4;

    private void render() {
        root.removeAllViews();
        root.addView(Ui.text(this, "무선 디버깅 설정", 24, Ui.TEXT, true));
        TextView d = Ui.text(this, "처음 한 번만 하면 돼요. 그다음부터는 재부팅해도 앱이 알아서 켜요.", 15, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 6), 0, 0);
        root.addView(d);
        LinearLayout note = Ui.box(this, OnboardingActivity.DEV_NOTE, Ui.GRAY_SOFT, Ui.SUB);
        ((LinearLayout.LayoutParams) note.getLayoutParams()).bottomMargin = Ui.dp(this, 12);
        root.addView(note);

        boolean dev = AdbActions.developerOptionsOn(this);
        boolean wifi = AdbActions.wifiConnected(this);
        boolean paired = prefs.paired();
        boolean up = Boolean.TRUE.equals(helperUp);
        int now = !dev ? DEV : !wifi && !paired ? WIFI : !paired ? PAIR : !up ? SERVER : ALL_DONE;

        root.addView(step(1, "개발자 옵션 켜기", dev, now == DEV, this::devBody));
        root.addView(step(2, "와이파이 연결", wifi || paired, now == WIFI, this::wifiBody));
        root.addView(step(3, "무선 디버깅 페어링", paired, now == PAIR, this::pairBody));
        root.addView(step(4, "권한 서버 켜기", up, now == SERVER, this::serverBody));

        if (now == ALL_DONE) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.infoRow(this, R.drawable.ic_check, Ui.OK_SOFT, Ui.OK, "설정 완료!",
                    "재부팅해도 와이파이에 연결되면 알아서 켜져요."));
            c.addView(Ui.box(this, "개발자 옵션과 USB 디버깅은 켜 둔 채로 두세요. 끄면 권한 서버가 꺼지고, "
                    + "그동안은 기본 방식으로 동작해요.", Ui.GRAY_SOFT, Ui.SUB));
            c.addView(Ui.box(this, "차 안에서 오토가 이미 연결된 상태로 켰다면, 이번 운전에는 적용이 안 될 수 있어요. "
                    + "오토를 껐다 켤 필요 없이 다음 시동부터 자동으로 돼요.", Ui.GRAY_SOFT, Ui.SUB));
            boolean back = getIntent().getBooleanExtra(EXTRA_RETURN, false);
            if (Build.VERSION.SDK_INT >= 35 && !back) {
                Button test = Ui.button(this, "이어폰 연결 설정 이어서 하기 (1분)", true);
                test.setOnClickListener(v -> {
                    prefs.setWay(Prefs.WAY_HELPER);
                    startActivity(new Intent(this, EarphoneTestActivity.class));
                    finish();
                });
                c.addView(test);
            }
            Button fin = Ui.button(this, back ? "이어폰 연결 설정으로 돌아가기" : "다 됐어요",
                    back || Build.VERSION.SDK_INT < 35);
            fin.setOnClickListener(v -> {
                prefs.setWay(Prefs.WAY_HELPER);
                if (prefs.enabled()) RouterService.refresh(this);
                finish();
            });
            c.addView(fin);
            root.addView(c);
        }
    }

    interface Body {
        void fill(LinearLayout card);
    }

    private LinearLayout step(int n, String title, boolean ok, boolean open, Body body) {
        LinearLayout c = Ui.card(this);
        LinearLayout r = Ui.row(this);
        View mark;
        if (ok) {
            mark = Ui.badge(this, R.drawable.ic_check, Ui.OK, 0xFFFFFFFF, 28);
        } else {
            TextView num = Ui.text(this, String.valueOf(n), 14, open ? 0xFFFFFFFF : Ui.SUB, true);
            num.setGravity(android.view.Gravity.CENTER);
            num.setBackground(Ui.round(open ? Ui.ACCENT : Ui.LINE, Ui.dp(this, 14)));
            num.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));
            mark = num;
        }
        r.addView(mark);
        TextView t = Ui.text(this, title, 17, ok || open ? Ui.TEXT : Ui.SUB, true);
        t.setPadding(Ui.dp(this, 12), 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (ok) r.addView(Ui.text(this, "완료", 13, Ui.OK, true));
        c.addView(r);
        if (open) body.fill(c);
        return c;
    }

    private TextView body(String s) {
        TextView b = Ui.text(this, s, 15, Ui.TEXT, false);
        b.setPadding(0, Ui.dp(this, 12), 0, 0);
        return b;
    }

    private void devBody(LinearLayout c) {
        boolean samsung = Build.MANUFACTURER.equalsIgnoreCase("samsung");
        c.addView(body(samsung
                ? "① 설정 → 휴대전화 정보 → 소프트웨어 정보로 가요\n② '빌드번호'를 7번 톡톡 눌러요\n③ 화면 잠금 비밀번호를 넣으면 켜져요"
                : "① 설정 → 휴대전화 정보로 가요\n② '빌드 번호'를 7번 톡톡 눌러요\n③ 화면 잠금 비밀번호를 넣으면 켜져요"));
        c.addView(Ui.box(this, "다 되면 이 화면으로 돌아오세요. 자동으로 다음 단계로 넘어가요.", Ui.GRAY_SOFT, Ui.SUB));
        Button b = Ui.button(this, "휴대전화 정보 열기", true);
        b.setOnClickListener(v -> open(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)));
        c.addView(b);
    }

    private void wifiBody(LinearLayout c) {
        c.addView(body("무선 디버깅은 와이파이에서만 돼요. 집이나 회사 와이파이에 연결해 주세요."));
        Button b = Ui.button(this, "와이파이 설정 열기", true);
        b.setOnClickListener(v -> open(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        c.addView(b);
    }

    private void pairBody(LinearLayout c) {
        if (needsNotification()) {
            c.addView(body("페어링 코드는 알림에서 입력해요. 먼저 알림을 허용해 주세요."));
            Button b = Ui.button(this, "알림 허용하기", true);
            b.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2));
            c.addView(b);
            return;
        }
        c.addView(body("① 아래 버튼을 눌러 개발자 옵션을 열어요\n"
                + "② '무선 디버깅'을 켜고, 묻는 창에서 '이 네트워크에서 항상 허용'에 체크한 뒤 '허용'\n"
                + "③ '무선 디버깅' 글자를 눌러 들어가서 '페어링 코드로 기기 페어링'을 눌러요\n"
                + "④ 6자리 코드가 보이면, 화면 위에서 알림창을 내려 '깃털 이어폰' 알림의 '코드 입력'에 넣어요"));
        String st = PairingService.state;
        if (st != null) {
            boolean bad = st.startsWith("실패") || st.contains("다시");
            c.addView(Ui.box(this, "지금: " + st, bad ? Ui.WARN_SOFT : Ui.ACCENT_SOFT, bad ? Ui.WARN : Ui.ACCENT));
        }
        Button b = Ui.button(this, st == null ? "개발자 옵션 열고 시작하기" : "개발자 옵션 다시 열기", true);
        b.setOnClickListener(v -> {
            startForegroundService(new Intent(this, PairingService.class).setAction(PairingService.ACTION_START));
            openDeveloperOptions();
        });
        c.addView(b);
    }

    private void serverBody(LinearLayout c) {
        if (starting) {
            c.addView(body("켜는 중이에요…"));
            return;
        }
        c.addView(body("페어링이 끝났어요. 아래 버튼을 누르면 권한 서버를 켜요."));
        if (startError != null) {
            c.addView(Ui.box(this, startError, Ui.WARN_SOFT, Ui.WARN));
            String diag = prefs.lastDiag();
            if (!diag.isEmpty()) {
                LinearLayout box = Ui.box(this, null, Ui.GRAY_SOFT, Ui.SUB);
                box.addView(Ui.text(this, "원인 기록 (아래 '기록 복사'를 눌러 보내 주세요)", 13, Ui.SUB, true));
                String tail = diag.length() > 1500 ? "…" + diag.substring(diag.length() - 1500) : diag;
                TextView t = Ui.text(this, tail, 11, Ui.TEXT, false);
                t.setTypeface(android.graphics.Typeface.MONOSPACE);
                t.setTextIsSelectable(true);
                t.setPadding(0, Ui.dp(this, 6), 0, 0);
                box.addView(t);
                c.addView(box);
                Button copy = Ui.button(this, "기록 복사", false);
                copy.setOnClickListener(v -> {
                    android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("깃털 이어폰 기록", diag));
                    Ui.toast(this, "복사했어요. 채팅에 붙여 넣어 주세요");
                });
                c.addView(copy);
            }
        }
        Button again = Ui.button(this, "권한 서버 켜기", true);
        again.setOnClickListener(v -> {
            starting = true;
            startError = null;
            render();
            new Thread(() -> {
                String r = AdbActions.ensureHelper(this, true);
                runOnUiThread(() -> {
                    starting = false;
                    if (r.startsWith("OK")) {
                        prefs.setWay(Prefs.WAY_HELPER);
                        RouterService.refresh(this);
                    } else {
                        startError = explain(r);
                    }
                    lastSignature = "";
                    checkHelper();
                });
            }).start();
        });
        c.addView(again);
        Button redo = Ui.textButton(this, "페어링 다시 하기");
        redo.setOnClickListener(v -> {
            prefs.setPaired(false);
            lastSignature = "";
            render();
        });
        c.addView(redo);
    }

    private static String explain(String r) {
        if (r.contains("no wifi")) return "와이파이에 연결돼 있지 않아요.";
        if (r.contains("untrusted")) return "이 와이파이에서 무선 디버깅이 허용되지 않았어요. 개발자 옵션 → 무선 디버깅을 켜고 "
                + "'이 네트워크에서 항상 허용'을 눌러 주세요.";
        if (r.contains("wireless debugging off")) return "개발자 옵션에서 '무선 디버깅'을 켠 뒤 다시 눌러 주세요.";
        if (r.contains("connect")) return "무선 디버깅에 접속하지 못했어요. 무선 디버깅이 켜져 있는지 확인하고 다시 눌러 주세요. "
                + "계속 안 되면 '페어링 다시 하기'를 눌러 주세요.";
        return "켜지 못했어요: " + r;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        lastSignature = "";
        render();
    }

    private void openDeveloperOptions() {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        // 설정 앱이 지원하면 '무선 디버깅' 항목을 바로 강조해 줌
        Bundle args = new Bundle();
        args.putString(":settings:fragment_args_key", "toggle_adb_wireless");
        i.putExtra(":settings:fragment_args_key", "toggle_adb_wireless");
        i.putExtra(":settings:show_fragment_args", args);
        open(i);
    }

    private void open(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }
}
