package com.feather.earphone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.feather.earphone.core.DevicePicker;
import com.feather.earphone.core.L;
import com.feather.earphone.core.Prefs;

import java.util.Arrays;

/**
 * 자동 테스트(에뮬레이터)용 명령 수신기. android.permission.DUMP가 필요해서 셸(adb)만 보낼 수 있음.
 * 예) am broadcast -n com.feather.earphone/.TestReceiver --es cmd direct --es targets a.b.c --ei mode 9
 */
public class TestReceiver extends BroadcastReceiver {
    private static Boolean pairedBeforeSim;

    @Override
    public void onReceive(Context context, Intent intent) {
        Prefs p = new Prefs(context);
        String cmd = intent.getStringExtra("cmd");
        L.i("TESTCMD " + cmd);
        if (cmd == null) return;
        switch (cmd) {
            case "direct":
            case "helper":
            case "auto": {
                String targets = intent.getStringExtra("targets");
                if (targets != null) p.setTargets(Arrays.asList(targets.split(",")));
                p.setDeviceMode(intent.getIntExtra("mode", DevicePicker.MODE_AUTO));
                if (cmd.equals("direct")) p.setWay(Prefs.WAY_DIRECT);
                else if (cmd.equals("helper")) p.setWay(Prefs.WAY_HELPER);
                else p.setWay(Prefs.WAY_UNKNOWN);
                String token = intent.getStringExtra("token");
                if (token != null) p.setHelperToken(token);
                int port = intent.getIntExtra("port", -1);
                if (port > 0) p.setHelperPort(port);
                p.setEnabled(true);
                RouterService.refresh(context);
                break;
            }
            case "sim": {
                boolean on = intent.getBooleanExtra("on", false);
                PendingResult pr = goAsync();
                new Thread(() -> {
                    String r = new com.feather.earphone.core.HelperClient(p.helperToken(), p.helperPort()).sim(on);
                    L.i("TESTRESULT sim on=" + on + " reply=" + r);
                    RouterService.refresh(context);
                    pr.finish();
                }).start();
                break;
            }
            case "onboarded":
                p.setOnboarded(intent.getBooleanExtra("on", true));
                break;
            case "page": {
                // 화면 캡처용: 처음 설정 안내의 한 화면을 바로 띄움 (앱이 앞에 떠 있을 때만 가능)
                Intent i = new Intent(context, OnboardingActivity.class)
                        .putExtra(OnboardingActivity.EXTRA_PAGE, intent.getStringExtra("name"))
                        .putExtra(OnboardingActivity.EXTRA_PREVIEW, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                context.startActivity(i);
                break;
            }
            case "fakeaa": {
                // 권한 서버 안의 오토 흉내 켜기/끄기 (점검 기능 시험용)
                final boolean on = intent.getBooleanExtra("on", true);
                final PendingResult pr = goAsync();
                new Thread(() -> {
                    String r = new com.feather.earphone.core.HelperClient(p.helperToken(), p.helperPort()).fakeAa(on);
                    com.feather.earphone.core.L.i("TESTRESULT fakeaa " + (on ? "on" : "off") + " result=" + r);
                    pr.finish();
                }).start();
                break;
            }
            case "diag": {
                // 원인 기록(소리 규칙 등록 순서) 읽기가 실제 시스템 출력에서 되는지 확인용
                final PendingResult pr2 = goAsync();
                new Thread(() -> {
                    String d = new com.feather.earphone.core.HelperClient(p.helperToken(), p.helperPort()).diag();
                    com.feather.earphone.core.L.i("TESTRESULT diagmix order="
                            + com.feather.earphone.core.MixOrder.compact(d)
                            + " aaFirst=" + com.feather.earphone.core.MixOrder.aaBeforeSlots(d));
                    com.feather.earphone.core.L.i("DIAGRAW " + (d == null ? "null" : d.replace('\n', '¶')));
                    pr2.finish();
                }).start();
                break;
            }
            case "usbsim": {
                // USB 디버깅이 꺼진/켜진 상황 흉내 (실제로 끄면 테스트 연결이 끊겨서 흉내만 냄).
                // 테스트에서는 무선 디버깅 페어링 없이 권한 서버를 띄워서, 흉내 내는 동안만 '설정 마침'으로 둠
                boolean on = intent.getBooleanExtra("on", true);
                if (!on) {
                    pairedBeforeSim = p.paired();
                    p.setPaired(true);
                } else if (pairedBeforeSim != null) {
                    p.setPaired(pairedBeforeSim);
                    pairedBeforeSim = null;
                }
                Intent si = new Intent(context, RouterService.class).setAction(RouterService.ACTION_USB_TEST)
                        .putExtra("on", intent.getBooleanExtra("on", true));
                context.startForegroundService(si);
                break;
            }
            case "players": {
                // 실제 재생 중인 소리와 나가는 기기 읽기 확인용
                final PendingResult pr3 = goAsync();
                new Thread(() -> {
                    String pl = new com.feather.earphone.core.HelperClient(p.helperToken(), p.helperPort()).players();
                    boolean ok = pl != null && !pl.startsWith("err") && pl.contains(":2:");
                    com.feather.earphone.core.L.i("TESTRESULT players ok=" + ok + " " + pl);
                    pr3.finish();
                }).start();
                break;
            }
            case "earphonetest": {
                context.startActivity(new Intent(context, EarphoneTestActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                break;
            }
            case "launchcmd": {
                // CI가 앱과 똑같은 명령으로 권한 서버를 띄우도록 명령을 알려 줌
                String launch = com.feather.earphone.adb.AdbActions.launchCommand(context.getApplicationInfo().sourceDir,
                        intent.getStringExtra("token"), intent.getIntExtra("port", 47231),
                        intent.getBooleanExtra("test", false));
                com.feather.earphone.core.L.i("LAUNCHCMD:" + launch);
                break;
            }
            case "setup": {
                context.startActivity(new Intent(context, SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                break;
            }
            case "tone":
                RouterService.playTone(context);
                break;
            case "stop":
                p.setEnabled(false);
                RouterService.refresh(context);
                break;
            default:
                L.i("TESTCMD unknown " + cmd);
        }
    }
}
