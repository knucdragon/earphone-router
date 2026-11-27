package com.feather.earphone;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.feather.earphone.adb.AdbActions;
import com.feather.earphone.adb.PairingService;
import com.feather.earphone.core.HelperClient;
import com.feather.earphone.core.HelperProtocol;
import com.feather.earphone.core.Prefs;

/** 무선 디버깅 권한 서버 최초 설정 (처음 한 번만) */
public class SetupActivity extends Activity {
    private LinearLayout root;
    private Prefs prefs;
    private volatile Boolean helperUp;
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
        render();
        checkHelper();
    }

    @Override
    protected void onPause() {
        unregisterReceiver(done);
        super.onPause();
    }

    private void checkHelper() {
        new Thread(() -> {
            int v = new HelperClient(prefs.helperToken(), prefs.helperPort()).ping();
            helperUp = v == HelperProtocol.VERSION;
            runOnUiThread(this::render);
        }).start();
    }

    private void render() {
        root.removeAllViews();
        root.addView(Ui.text(this, "무선 디버깅 설정", 24, Ui.TEXT, true));
        TextView d = Ui.text(this, "이 폰에서 다른 앱 소리 경로를 바꾸려면 시스템 권한이 필요해요. "
                + "처음 한 번만 아래 순서대로 해 주세요. 와이파이에 연결돼 있어야 해요.", 14, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 16));
        root.addView(d);

        boolean dev = AdbActions.developerOptionsOn(this);
        LinearLayout s1 = step("1. 개발자 옵션 켜기", dev,
                "설정 → 휴대전화 정보 → 소프트웨어 정보 → '빌드번호'를 7번 누르세요.");
        if (!dev) {
            Button b = Ui.button(this, "휴대전화 정보 열기", true);
            b.setOnClickListener(v -> open(Settings.ACTION_DEVICE_INFO_SETTINGS));
            s1.addView(b);
        }
        root.addView(s1);

        boolean paired = prefs.paired();
        LinearLayout s2 = step("2. 무선 디버깅 페어링", paired,
                "① 아래 버튼을 누르면 개발자 옵션이 열려요\n"
                        + "② '무선 디버깅'을 켜고 '이 네트워크에서 항상 허용'에 체크\n"
                        + "③ '무선 디버깅'을 눌러 들어가 '페어링 코드로 기기 페어링'을 누르기\n"
                        + "④ 화면 위에서 알림창을 내려 '코드 입력'에 6자리 숫자를 넣기");
        Button pair = Ui.button(this, paired ? "다시 페어링" : "페어링 시작", !paired && dev);
        pair.setOnClickListener(v -> {
            startForegroundService(new Intent(this, PairingService.class).setAction(PairingService.ACTION_START));
            open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        });
        s2.addView(pair);
        root.addView(s2);

        boolean up = Boolean.TRUE.equals(helperUp);
        boolean boot = AdbActions.canWriteSecureSettings(this);
        LinearLayout s3 = step("3. 권한 서버", up,
                (helperUp == null ? "확인 중…" : up ? "실행 중이에요." : "꺼져 있어요.")
                        + (boot ? "\n재부팅해도 와이파이에 연결되면 자동으로 켜져요." : "\n페어링을 마치면 자동 시작 권한도 함께 받아요."));
        if (paired && !up) {
            Button again = Ui.button(this, "권한 서버 켜기", true);
            again.setOnClickListener(v -> {
                again.setEnabled(false);
                again.setText("켜는 중…");
                new Thread(() -> {
                    String r = AdbActions.ensureHelper(this, false, null);
                    runOnUiThread(() -> {
                        TextView res = Ui.text(this, r.startsWith("OK") ? "켜졌어요" : "실패: " + r, 13,
                                r.startsWith("OK") ? Ui.OK : Ui.WARN, false);
                        root.addView(res);
                        if (r.startsWith("OK")) {
                            prefs.setWay(Prefs.WAY_HELPER);
                            RouterService.refresh(this);
                        }
                        checkHelper();
                    });
                }).start();
            });
            s3.addView(again);
        }
        root.addView(s3);

        if (up) {
            Button fin = Ui.button(this, "다 됐어요", true);
            fin.setOnClickListener(v -> {
                prefs.setWay(Prefs.WAY_HELPER);
                if (prefs.enabled()) RouterService.refresh(this);
                finish();
            });
            root.addView(fin);
        }
    }

    private LinearLayout step(String title, boolean ok, String body) {
        LinearLayout c = Ui.card(this);
        LinearLayout r = Ui.row(this);
        r.addView(Ui.text(this, title, 17, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        r.addView(Ui.text(this, ok ? "완료" : "필요", 13, ok ? Ui.OK : Ui.WARN, true));
        c.addView(r);
        TextView b = Ui.text(this, body, 14, Ui.SUB, false);
        b.setPadding(0, Ui.dp(this, 8), 0, 0);
        c.addView(b);
        return c;
    }

    private void open(String action) {
        try {
            startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }
}
