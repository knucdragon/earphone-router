#!/usr/bin/env bash
# 에뮬레이터 자동 테스트
#  - 가짜 안드로이드 오토(FakeAndroidAuto)가 미디어 소리를 전부 REMOTE_SUBMIX(25)로 가로챔
#  - 테스트 플레이어 A(스포티파이 역할)만 규칙에 넣고, B(다른 앱)는 그대로 둠
#  - 기대: A는 폰 스피커(2)로 빠져나오고, B는 계속 오토 쪽(25)에 남음
API="$1"
OUT=ci/out
mkdir -p "$OUT"
set -x

adb wait-for-device
adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 1; done'
adb shell settings put global package_verifier_enable 0 || true
adb install -r -g out/feather-earphone.apk
adb install -r -g out/tp-a.apk
adb install -r -g out/tp-b.apk
APP=com.feather.earphone
A=com.feather.testplayer.a
B=com.feather.testplayer.b
# 배터리 예외 → 셸 명령으로 시작해도 포그라운드 서비스가 막히지 않음
adb shell cmd deviceidle whitelist +$APP +$A +$B
adb shell pm grant $APP android.permission.POST_NOTIFICATIONS || true
APK_TP=$(adb shell pm path $A | head -n1 | cut -d: -f2 | tr -d '\r')
APK_APP=$(adb shell pm path $APP | head -n1 | cut -d: -f2 | tr -d '\r')
adb shell getprop ro.build.version.release > "$OUT/android_version.txt"
adb shell dumpsys package $A | grep -m1 userId= > "$OUT/uid_a.txt" || true

phase() { adb shell log -t ERPHASE "$1"; echo "=== $1"; }
snap() { adb shell dumpsys audio > "$OUT/dumpsys_audio_$1.txt" 2>&1; adb shell dumpsys media.audio_policy > "$OUT/dumpsys_policy_$1.txt" 2>&1; }
fakeaa_start() {
  adb shell "CLASSPATH=$APK_TP nohup app_process /system/bin --nice-name=fakeaa com.feather.testplayer.FakeAndroidAuto > /data/local/tmp/fakeaa.log 2>&1 &"
  for i in $(seq 1 30); do
    adb shell cat /data/local/tmp/fakeaa.log 2>/dev/null | grep -q "FAKEAA sink" && break
    sleep 1
  done
  adb shell cat /data/local/tmp/fakeaa.log
  sleep 2
}
# 앱이 실제로 쓰는 실행 명령을 앱에서 받아 그대로 실행함 (앱과 CI가 같은 명령을 쓰도록)
helper_launch() {
  send --es cmd launchcmd --es token citoken123 --ei port 47231 --ez test "$1"
  sleep 2
  CMD=$(adb logcat -d -s EarphoneRouter:I | grep "LAUNCHCMD:" | tail -n1 | sed 's/.*LAUNCHCMD://' | tr -d '\r')
  echo "helper launch: $CMD"
  adb shell "$CMD"
}
fakeaa_stop() { adb shell "pkill -f fakeaa" || adb shell "killall fakeaa" || true; sleep 2; }
send() { adb shell am broadcast -n $APP/.TestReceiver "$@"; }

adb logcat -c
# 처음 설정 안내는 화면 캡처 단계에서 따로 확인 (테스트 단계에서는 바로 메인 화면이 뜨게)
send --es cmd onboarded --ez on true

phase P0_baseline
adb shell am start-foreground-service -n $A/com.feather.testplayer.PlayerService
adb shell am start-foreground-service -n $B/com.feather.testplayer.PlayerService
sleep 12

phase P1_fake_android_auto
fakeaa_start
sleep 12
snap P1

phase P2_direct_after_aa
send --es cmd direct --es targets $A --ei mode 9
sleep 14
snap P2

phase P3_direct_then_aa_restarted
fakeaa_stop
fakeaa_start
sleep 14
snap P3

phase P4_direct_stopped
send --es cmd stop
sleep 12

phase P5_earphone_first_then_aa
# 실제로 흔한 순서: 이어폰(규칙)이 먼저, 그다음 오토 연결. 방식은 앱이 스스로 고름(자동)
fakeaa_stop
send --es cmd auto --es targets $A --ei mode 9
sleep 6
fakeaa_start
sleep 12
snap P5

phase P5b_no_earphone
# 이어폰이 하나도 없으면(자동 모드: 유선·블루투스만 후보) 규칙을 지워 고른 앱도 차(오토)로 가야 함
send --es cmd auto --es targets $A --ei mode 0
sleep 12

phase P5_end
send --es cmd stop
sleep 4

phase P6_helper_after_aa
helper_launch false
sleep 3
send --es cmd helper --es targets $A --ei mode 9 --es token citoken123 --ei port 47231
sleep 14
snap P6
# 권한 서버가 adbd 묶음(cgroup)에서 빠져나왔는지 (무선 디버깅을 꺼도 살아남는 조건)
HP=$(adb shell pidof feather_earphone | tr -d '\r' | awk '{print $1}')
AP=$(adb shell pidof adbd | tr -d '\r' | awk '{print $1}')
{ echo "helper_pid=$HP"; echo "adbd_pid=$AP"; echo "--- helper"; adb shell cat /proc/$HP/cgroup; echo "--- adbd"; adb shell cat /proc/$AP/cgroup; } > "$OUT/cgroup.txt" 2>&1

phase P7_helper_then_aa_restarted
fakeaa_stop
fakeaa_start
sleep 14
snap P7

adb shell cat /data/local/tmp/feather_earphone.log > "$OUT/helper.log" 2>&1 || true

phase P7b_helper_down_fallback
# 권한 서버가 꺼진 상황(재부팅 직후 와이파이 없음 등): 앱 권한 방식으로 대신 동작해야 함
adb shell "pkill -f feather_earphone" || true
sleep 2
send --es cmd helper --es targets $A --ei mode 9 --es token citoken123 --ei port 47231
sleep 8
fakeaa_stop
fakeaa_start
sleep 14

phase P8_tone
send --es cmd tone
sleep 6

phase Q0_standby_setup
# 권한 서버를 오토보다 먼저 띄움 (= 재부팅 직후 상황). 테스트 모드: 폰 스피커를 '이어폰'으로 보고 연결·분리는 SIM 명령으로 흉내 냄
send --es cmd stop
sleep 3
adb shell "pkill -f feather_earphone" || true
fakeaa_stop
helper_launch true
sleep 3
send --es cmd helper --es targets $A --ei mode 9 --es token citoken123 --ei port 47231
sleep 6
fakeaa_start
sleep 4

phase Q1_aa_no_earphone
sleep 12

phase Q2_earphone_after_aa
send --es cmd sim --ez on true
sleep 14

phase Q3_earphone_removed
send --es cmd sim --ez on false
sleep 14

phase Q4_earphone_again
send --es cmd sim --ez on true
sleep 14
snap Q4

phase Q5_end

phase T0_inhelper_setup
# 점검 기능: 바깥 가짜 오토는 끄고, 권한 서버 안의 오토 흉내(FAKEAA)로 같은 상황을 만듦
fakeaa_stop
send --es cmd sim --ez on false
sleep 6

phase T1_inhelper_aa_no_earphone
send --es cmd fakeaa --ez on true
sleep 14

phase T1b_diag_order
# 원인 기록: 실제 dumpsys 출력에서 규칙 순서(대기 규칙 → 오토 흉내)를 읽어 내는지
send --es cmd diag
sleep 8

phase T1c_players
# 실제 재생 중인 앱 소리가 어디로 나가는지 읽는지 (테스트 플레이어들이 재생 중)
send --es cmd players
sleep 6

phase T1d_usb_off_alert
# USB 디버깅이 꺼지면(보안 위험 자동 차단 등) 바로 알림이 뜨고, 다시 켜면 알림이 사라지고 권한 서버를 다시 확인하는지
send --es cmd usbsim --ez on false
sleep 4
adb exec-out screencap -p > "$OUT/screen_7_usb_off_alert.png" || true
if adb shell dumpsys notification --noredact 2>/dev/null | grep -q "권한 서버가 꺼졌어요"; then POSTED=yes; else POSTED=no; fi
adb shell log -t FeatherCI "TESTRESULT alert posted=$POSTED"
send --es cmd usbsim --ez on true
sleep 8

phase T2_earphone_after_inhelper_aa
send --es cmd sim --ez on true
sleep 14

phase T3_inhelper_aa_off
send --es cmd fakeaa --ez on false
sleep 12

phase T4_check_screen
# 점검 화면을 실제로 띄워서 '이어폰을 꽂아 주세요' 단계까지 가는지 확인 (에뮬레이터에는 C타입 이어폰이 없어 거기서 멈춤)
send --es cmd sim --ez on false
adb shell am start -n $APP/.MainActivity
sleep 4
send --es cmd earphonetest
sleep 22
adb exec-out screencap -p > "$OUT/screen_6_earphonetest.png"

phase T5_end
# 화면을 닫으면 오토 흉내도 꺼짐 (단계 기록이 섞이지 않게 단계를 나눈 뒤 닫음)
adb shell input keyevent 4
sleep 4
adb shell cat /data/local/tmp/feather_earphone.log > "$OUT/helper2.log" 2>&1 || true

phase P9_screens
SIZE=$(adb shell wm size | tail -n1 | awk '{print $NF}' | tr -d '\r')
W=${SIZE%x*}; H=${SIZE#*x}
X=$((W/2)); Y1=$((H*80/100)); Y2=$((H*25/100))
cap() { adb exec-out screencap -p > "$OUT/$1.png"; }
# 1) 처음 설정 안내 화면들
adb shell am start -n $APP/.MainActivity
sleep 4
for pg in welcome notify battery apps check done; do
  send --es cmd page --es name $pg
  if [ "$pg" = "check" ]; then sleep 6; else sleep 3; fi
  cap "screen_o_$pg"
done
# 2) 메인 화면 (접힘) → 자세한 설정 펼침 → 스크롤
adb shell am start -n $APP/.MainActivity --activity-clear-top
sleep 4
cap screen_1_main
adb shell am start -n $APP/.MainActivity --activity-clear-top --ez expand true
sleep 3
adb shell input swipe $X $Y1 $X $Y2 400
sleep 2
cap screen_2_main_advanced
adb shell input swipe $X $Y1 $X $Y2 400
sleep 2
cap screen_3_main_bottom
adb shell input swipe $X $Y2 $X $Y1 300
adb shell input swipe $X $Y2 $X $Y1 300
adb shell input swipe $X $Y2 $X $Y1 300
sleep 1
# 3) 앱 고르기 ('+ 앱 추가'가 첫 화면 아래에 있어서 조금 내림)
adb shell input swipe $X $Y1 $X $((H*50/100)) 400
sleep 2
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb pull /sdcard/ui.xml "$OUT/ui_main.xml" >/dev/null 2>&1
XY=$(python3 ci/find_text.py "$OUT/ui_main.xml" "+ 앱 추가")
[ -z "$XY" ] && XY=$(python3 ci/find_text.py "$OUT/ui_main.xml" "앱 고르기")
if [ -n "$XY" ]; then adb shell input tap $XY; sleep 3; cap screen_4_picker; adb shell input keyevent 4; sleep 1; fi
# 4) 무선 디버깅 설정
send --es cmd setup
sleep 4
cap screen_5_setup

phase P9_end
adb shell cat /data/local/tmp/fakeaa.log > "$OUT/fakeaa.log" 2>&1 || true
adb logcat -d -v time > "$OUT/logcat_full.txt"
adb logcat -d -v brief -s ERPHASE:I ERTEST:I EarphoneRouter:* FAKEAA:* AudioPolicy:* AudioService:* > "$OUT/logcat.txt"
python3 ci/summarize.py "$OUT" "$API" > "$OUT/report.md" || true
cat "$OUT/report.md"
exit 0
