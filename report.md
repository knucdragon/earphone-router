# 에뮬레이터 테스트 결과

## API 34 (Android 14)

| 단계 | 내용 | A(고른 앱) 새 소리 | A 재생 중 소리 | B(다른 앱) | 앱 감지 | 결과 |
|---|---|---|---|---|---|---|
| P0 | 기본 상태 (오토 없음) | 폰 스피커 | 폰 스피커 | 폰 스피커 | - | 통과 |
| P1 | 가짜 오토가 미디어 소리 전체를 가로챔 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| P2 | [앱 권한] 오토가 먼저 연결된 뒤 켬 → 적용 안 됨을 앱이 감지·안내 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P3 | [앱 권한] 오토 다시 연결 → 자동 적용 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P4 | 끄면 원래대로 오토로 돌아감 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| P5 | [자동 선택] 이어폰 먼저, 그다음 오토 연결 (흔한 순서) | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| P5b | 이어폰이 없으면 고른 앱도 차(오토)로 나감 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P6 | [무선 디버깅] 오토가 먼저 연결된 뒤 켬 → 감지·안내 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P7 | [무선 디버깅] 오토 다시 연결 → 자동 적용 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P7b | [무선 디버깅] 권한 서버가 꺼져 있으면 기본 방식으로 대신 동작 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| Q1 | [대기 규칙] 오토 연결, 이어폰 없음 → 고른 앱도 차로 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| Q2 | [대기 규칙] 오토 연결 뒤에 이어폰 연결 → 자동으로 이어폰 (안드로이드 14 미지원 → 차로 유지) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| Q3 | [대기 규칙] 이어폰 분리 → 다시 차로 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| Q4 | [대기 규칙] 이어폰 다시 연결 → 다시 이어폰 (안드로이드 14 미지원 → 차로 유지) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| T1 | [점검 기능] 권한 서버 안의 오토 흉내가 소리를 가로챔 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T1b | [원인 기록] 시스템 규칙 순서를 읽음 (대기 규칙이 오토 흉내보다 앞) (안드로이드 14: 대기 규칙 없음 → 오토 흉내만) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T1c | [실제 소리 확인] 재생 중인 앱 소리와 나가는 기기를 읽음 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T2 | [점검 기능] 오토 흉내 켠 뒤 이어폰 연결 → 이어폰 (안드로이드 14 미지원 → 차로 유지) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| T3 | [점검 기능] 오토 흉내를 끄면 원래대로 | 폰 스피커 | 폰 스피커 | 폰 스피커 | 맞음 | 통과 |
| T4 | [점검 기능] 점검 화면이 오토 흉내를 켜고 '이어폰을 꽂아 주세요'까지 진행 (안드로이드 14: '15 이상에서만 돼요' 안내) | 폰 스피커 | 폰 스피커 | 폰 스피커 | 맞음 | 통과 |

참고: 권한 서버 cgroup 이동 안 됨 (USB 디버깅을 켜 둬서 유지)

<details><summary>단계별 기록</summary>

- **P1_fake_android_auto**
  - `FAKEAA  ( 4215): registered result=0`
- **P2_direct_after_aa**
  - `TESTRESULT way=direct result=OK registered [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=direct result=OK unchanged [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **P3_direct_then_aa_restarted**
  - `TESTRESULT way=direct result=OK unchanged [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 5228): registered result=0`
  - `TESTRESULT way=direct result=OK unchanged [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **P4_direct_stopped**
  - `TESTRESULT disabled`
- **P5_earphone_first_then_aa**
  - `probe: OK registered [10192]@2|`
  - `TESTRESULT probe direct=true`
  - `TESTRESULT way=direct result=OK registered [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 6277): registered result=0`
  - `TESTRESULT way=direct result=OK unchanged [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=direct result=OK unchanged [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **P5b_no_earphone**
  - `TESTRESULT way=direct result=OK cleared device=없음`
- **P6_helper_after_aa**
  - `helper: started uid=2000 port=47231 version=4`
  - `helper: slots=`
  - `helper: apply OK cleared device=없음`
  - `helper: apply OK registered [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) registered_[10192,_10193]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **P7_helper_then_aa_restarted**
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 6892): registered result=0`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=2 want=2`
- **P7b_helper_down_fallback**
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK registered [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK unchanged [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 7046): registered result=0`
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK unchanged [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **Q1_aa_no_earphone**
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **Q2_earphone_after_aa**
  - `helper: sim connected=true`
  - `TESTRESULT sim on=true reply=OK sim true`
  - `helper: apply OK registered [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **Q3_earphone_removed**
  - `helper: sim connected=false`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT sim on=false reply=OK sim false`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **Q4_earphone_again**
  - `helper: sim connected=true`
  - `TESTRESULT sim on=true reply=OK sim true`
  - `helper: apply OK registered [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **T1_inhelper_aa_no_earphone**
  - `helper: fakeaa registered`
  - `helper: fakeaa on`
  - `TESTRESULT fakeaa on result=OK on`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT reregister OK 없음 cleared`
  - `TESTRESULT verify-after-reregister routed=25`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **T1b_diag_order**
  - `TESTRESULT diagmix order=L:REMOTE_SUBMIX aaFirst=true`
  - `helper: started uid=2000 port=47231 version=4 test¶13:17:54 helper: slots=¶13:17:54 helper: ready¶13:17:54 helper: apply OK cleared device=없음¶13:18:22 helper: sim connected=true¶13:18:22 helper: apply OK registered [10192, 10193]@2| device=폰 스피커(테스트)¶13:18:36 helper: sim connected=false¶13:18:36 helper: apply OK cleared device=없음¶13:18:50 helper: sim connected=true¶13:18:51 helper: apply OK registered [10192, 10193]@2| device=폰 스피커(테스트)¶13:19:07 helper: sim connected=false¶13:19:07 helper: apply OK cleared device=없음¶13:19:13 helper: fakeaa registered¶13:19:13 helper: fakeaa on¶`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **T1c_players**
  - `TESTRESULT players ok=true 1000:13:1:-1 10129:0:1:-1 10168:13:1:-1 10194:1:2:25 10193:1:2:25 10193:1:2:25`
- **T2_earphone_after_inhelper_aa**
  - `helper: sim connected=true`
  - `TESTRESULT sim on=true reply=OK sim true`
  - `helper: apply OK registered [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **T3_inhelper_aa_off**
  - `helper: fakeaa off`
  - `TESTRESULT fakeaa off result=OK off`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=2 want=2`
- **T4_check_screen**
  - `helper: sim connected=false`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT sim on=false reply=OK sim false`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT earphonetest state=INTRO`
  - `TESTRESULT earphonetest state=CHECK`
  - `TESTRESULT earphonetest state=UNSUPPORTED`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=2 want=2`
- **P8_tone**
  - `TESTRESULT tone routed=2`
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK unchanged [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **Q0_standby_setup**
  - `TESTRESULT disabled`
  - `helper: started uid=2000 port=47231 version=4 test`
  - `helper: slots=`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT way=helper result=OK 없음 cleared`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 7174): registered result=0`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT reregister OK 없음 cleared`
  - `TESTRESULT verify-after-reregister routed=25`
  - `TESTRESULT verify=aa_first`
- **T0_inhelper_setup**
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10192,_10193]@2|`
  - `TESTRESULT verify routed=2 want=2`
  - `helper: sim connected=false`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT sim on=false reply=OK sim false`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=2 want=2`
- **P9_screens**
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10192,_10193]@none`
  - `TESTRESULT verify routed=2 want=2`
  - `probe: OK registered [10192]@2|`
  - `TESTRESULT way=direct result=OK registered [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=direct result=OK unchanged [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=direct result=OK unchanged [10192, 10193]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`

</details>

## API 35 (Android 15)

| 단계 | 내용 | A(고른 앱) 새 소리 | A 재생 중 소리 | B(다른 앱) | 앱 감지 | 결과 |
|---|---|---|---|---|---|---|
| P0 | 기본 상태 (오토 없음) | 폰 스피커 | 폰 스피커 | 폰 스피커 | - | 통과 |
| P1 | 가짜 오토가 미디어 소리 전체를 가로챔 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| P2 | [앱 권한] 오토가 먼저 연결된 뒤 켬 → 적용 안 됨을 앱이 감지·안내 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P3 | [앱 권한] 오토 다시 연결 → 자동 적용 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P4 | 끄면 원래대로 오토로 돌아감 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| P5 | [자동 선택] 이어폰 먼저, 그다음 오토 연결 (흔한 순서) | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| P5b | 이어폰이 없으면 고른 앱도 차(오토)로 나감 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P6 | [무선 디버깅] 오토가 먼저 연결된 뒤 켬 → 감지·안내 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P7 | [무선 디버깅] 오토 다시 연결 → 자동 적용 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P7b | [무선 디버깅] 권한 서버가 꺼져 있으면 기본 방식으로 대신 동작 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| Q1 | [대기 규칙] 오토 연결, 이어폰 없음 → 고른 앱도 차로 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| Q2 | [대기 규칙] 오토 연결 뒤에 이어폰 연결 → 자동으로 이어폰 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| Q3 | [대기 규칙] 이어폰 분리 → 다시 차로 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| Q4 | [대기 규칙] 이어폰 다시 연결 → 다시 이어폰 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T1 | [점검 기능] 권한 서버 안의 오토 흉내가 소리를 가로챔 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T1b | [원인 기록] 시스템 규칙 순서를 읽음 (대기 규칙이 오토 흉내보다 앞) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T1c | [실제 소리 확인] 재생 중인 앱 소리와 나가는 기기를 읽음 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T2 | [점검 기능] 오토 흉내 켠 뒤 이어폰 연결 → 이어폰 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| T3 | [점검 기능] 오토 흉내를 끄면 원래대로 | 폰 스피커 | 폰 스피커 | 폰 스피커 | 맞음 | 통과 |
| T4 | [점검 기능] 점검 화면이 오토 흉내를 켜고 '이어폰을 꽂아 주세요'까지 진행 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |

참고: 권한 서버 cgroup 이동 안 됨 (USB 디버깅을 켜 둬서 유지)

<details><summary>단계별 기록</summary>

- **P1_fake_android_auto**
  - `FAKEAA  ( 3147): registered result=0`
- **P2_direct_after_aa**
  - `slot: register type=22 result=-1`
  - `slot: register type=3 result=-1`
  - `slot: register type=4 result=-1`
  - `slot: register type=11 result=-1`
  - `slot: register type=8 result=-1`
  - `slot: register type=26 result=-1`
  - `TESTRESULT slot probe=-`
  - `TESTRESULT way=direct result=OK registered [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=direct result=OK unchanged [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **P3_direct_then_aa_restarted**
  - `TESTRESULT way=direct result=OK unchanged [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 3852): registered result=0`
  - `TESTRESULT way=direct result=OK unchanged [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **P4_direct_stopped**
  - `TESTRESULT disabled`
- **P5_earphone_first_then_aa**
  - `probe: OK registered [10209]@2|`
  - `TESTRESULT probe direct=true`
  - `TESTRESULT way=direct result=OK registered [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 4487): registered result=0`
  - `TESTRESULT way=direct result=OK unchanged [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **P5b_no_earphone**
  - `TESTRESULT way=direct result=OK cleared device=없음`
- **P6_helper_after_aa**
  - `helper: started uid=2000 port=47231 version=4`
  - `slot: register type=22 result=-1`
  - `slot: register type=3 result=-1`
  - `slot: register type=4 result=-1`
  - `slot: register type=11 result=-1`
  - `slot: register type=8 result=-1`
  - `slot: register type=26 result=-1`
  - `helper: slots=`
  - `helper: apply OK cleared device=없음`
  - `helper: apply OK registered [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) registered_[10209,_10210]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10209,_10210]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **P7_helper_then_aa_restarted**
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10209,_10210]@2|`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 4670): registered result=0`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10209,_10210]@2|`
  - `TESTRESULT verify routed=2 want=2`
- **P7b_helper_down_fallback**
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK registered [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK unchanged [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 4739): registered result=0`
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK unchanged [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **Q1_aa_no_earphone**
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **Q2_earphone_after_aa**
  - `helper: sim connected=true`
  - `TESTRESULT sim on=true reply=OK sim true`
  - `slot: update type=2 active=true result=0`
  - `helper: apply OK slot type=2 device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) slot_type=2`
  - `TESTRESULT verify routed=2 want=2`
- **Q3_earphone_removed**
  - `helper: sim connected=false`
  - `TESTRESULT sim on=false reply=OK sim false`
  - `slot: update type=2 active=false result=0`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT reregister OK 없음 cleared`
  - `TESTRESULT verify-after-reregister routed=25`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **Q4_earphone_again**
  - `helper: sim connected=true`
  - `TESTRESULT sim on=true reply=OK sim true`
  - `slot: update type=2 active=true result=0`
  - `helper: apply OK slot type=2 device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) slot_type=2`
  - `TESTRESULT verify routed=2 want=2`
- **T1_inhelper_aa_no_earphone**
  - `helper: fakeaa registered`
  - `helper: fakeaa on`
  - `TESTRESULT fakeaa on result=OK on`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT reregister OK 없음 cleared`
  - `TESTRESULT verify-after-reregister routed=25`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **T1b_diag_order**
  - `TESTRESULT diagmix order=R:SPEAKER,L:REMOTE_SUBMIX aaFirst=true`
  - `helper: started uid=2000 port=47231 version=4 test¶13:18:29 slot: register type=2 result=0¶13:18:29 helper: slots=2¶13:18:29 helper: ready¶13:18:29 helper: apply OK cleared device=없음¶13:18:57 helper: sim connected=true¶13:18:57 slot: update type=2 active=true result=0¶13:18:57 helper: apply OK slot type=2 device=폰 스피커(테스트)¶13:19:11 helper: sim connected=false¶13:19:11 slot: update type=2 active=false result=0¶13:19:11 helper: apply OK cleared device=없음¶13:19:25 helper: sim connected=true¶13:19:25 slot: update type=2 active=true result=0¶13:19:25 helper: apply OK slot type=2 device=폰 스피커(테스트)¶13:19:41 helper: sim connected=false¶13:19:41 slot: update type=2 active=false result=0¶13:19:41 helper: apply OK cleared device=없음¶13:19:47 helper: fakeaa registered¶13:19:47 helper: fakeaa on¶`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **T1c_players**
  - `TESTRESULT players ok=true 1000:13:1:-1 10210:1:2:25 10211:1:2:25 10180:13:1:-1`
- **T2_earphone_after_inhelper_aa**
  - `helper: sim connected=true`
  - `TESTRESULT sim on=true reply=OK sim true`
  - `slot: update type=2 active=true result=0`
  - `helper: apply OK slot type=2 device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) slot_type=2`
  - `TESTRESULT verify routed=2 want=2`
- **T3_inhelper_aa_off**
  - `helper: fakeaa off`
  - `TESTRESULT fakeaa off result=OK off`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) slot_type=2`
  - `TESTRESULT verify routed=2 want=2`
- **T4_check_screen**
  - `helper: sim connected=false`
  - `TESTRESULT sim on=false reply=OK sim false`
  - `slot: update type=2 active=false result=0`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT earphonetest state=INTRO`
  - `TESTRESULT earphonetest state=CHECK`
  - `TESTRESULT earphonetest state=PREPARE`
  - `helper: fakeaa registered`
  - `helper: fakeaa on`
  - `TESTRESULT earphonetest state=PLUG`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=25 want=2`
- **P8_tone**
  - `TESTRESULT tone routed=2`
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK unchanged [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **Q0_standby_setup**
  - `TESTRESULT disabled`
  - `helper: started uid=2000 port=47231 version=4 test`
  - `slot: register type=2 result=0`
  - `helper: slots=2`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT way=helper result=OK 없음 cleared`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 4839): registered result=0`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT reregister OK 없음 cleared`
  - `TESTRESULT verify-after-reregister routed=25`
  - `TESTRESULT verify=aa_first`
- **T0_inhelper_setup**
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) slot_type=2`
  - `TESTRESULT verify routed=2 want=2`
  - `helper: sim connected=false`
  - `TESTRESULT sim on=false reply=OK sim false`
  - `slot: update type=2 active=false result=0`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=2 want=2`
- **P9_screens**
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10209,_10210]@none`
  - `TESTRESULT verify routed=2 want=2`
  - `probe: OK registered [10209]@2|`
  - `slot: register type=22 result=-1`
  - `slot: register type=3 result=-1`
  - `slot: register type=4 result=-1`
  - `slot: register type=11 result=-1`
  - `slot: register type=8 result=-1`
  - `slot: register type=26 result=-1`
  - `TESTRESULT way=direct result=OK registered [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=direct result=OK unchanged [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=direct result=OK unchanged [10209, 10210]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`

</details>

## API 36 (Android 16)

| 단계 | 내용 | A(고른 앱) 새 소리 | A 재생 중 소리 | B(다른 앱) | 앱 감지 | 결과 |
|---|---|---|---|---|---|---|
| P0 | 기본 상태 (오토 없음) | 폰 스피커 | 폰 스피커 | 폰 스피커 | - | 통과 |
| P1 | 가짜 오토가 미디어 소리 전체를 가로챔 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| P2 | [앱 권한] 오토가 먼저 연결된 뒤 켬 → 적용 안 됨을 앱이 감지·안내 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P3 | [앱 권한] 오토 다시 연결 → 자동 적용 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P4 | 끄면 원래대로 오토로 돌아감 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| P5 | [자동 선택] 이어폰 먼저, 그다음 오토 연결 (흔한 순서) | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| P5b | 이어폰이 없으면 고른 앱도 차(오토)로 나감 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P6 | [무선 디버깅] 오토가 먼저 연결된 뒤 켬 → 감지·안내 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P7 | [무선 디버깅] 오토 다시 연결 → 자동 적용 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| P7b | [무선 디버깅] 권한 서버가 꺼져 있으면 기본 방식으로 대신 동작 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| Q1 | [대기 규칙] 오토 연결, 이어폰 없음 → 고른 앱도 차로 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| Q2 | [대기 규칙] 오토 연결 뒤에 이어폰 연결 → 자동으로 이어폰 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| Q3 | [대기 규칙] 이어폰 분리 → 다시 차로 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| Q4 | [대기 규칙] 이어폰 다시 연결 → 다시 이어폰 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T1 | [점검 기능] 권한 서버 안의 오토 흉내가 소리를 가로챔 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T1b | [원인 기록] 시스템 규칙 순서를 읽음 (대기 규칙이 오토 흉내보다 앞) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T1c | [실제 소리 확인] 재생 중인 앱 소리와 나가는 기기를 읽음 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |
| T2 | [점검 기능] 오토 흉내 켠 뒤 이어폰 연결 → 이어폰 | 폰 스피커 | 폰 스피커 | 가짜 오토(REMOTE_SUBMIX) | - | 통과 |
| T3 | [점검 기능] 오토 흉내를 끄면 원래대로 | 폰 스피커 | 폰 스피커 | 폰 스피커 | 맞음 | 통과 |
| T4 | [점검 기능] 점검 화면이 오토 흉내를 켜고 '이어폰을 꽂아 주세요'까지 진행 | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 가짜 오토(REMOTE_SUBMIX) | 맞음 | 통과 |

참고: 권한 서버 cgroup 이동 안 됨 (USB 디버깅을 켜 둬서 유지)

<details><summary>단계별 기록</summary>

- **P1_fake_android_auto**
  - `FAKEAA  ( 2873): registered result=0`
- **P2_direct_after_aa**
  - `slot: register type=22 result=-1`
  - `slot: register type=3 result=-1`
  - `slot: register type=4 result=-1`
  - `slot: register type=11 result=-1`
  - `slot: register type=8 result=-1`
  - `slot: register type=26 result=-1`
  - `TESTRESULT slot probe=-`
  - `TESTRESULT way=direct result=OK registered [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **P3_direct_then_aa_restarted**
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 3909): registered result=0`
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **P4_direct_stopped**
  - `TESTRESULT disabled`
- **P5_earphone_first_then_aa**
  - `probe: OK registered [10216]@2|`
  - `TESTRESULT probe direct=true`
  - `TESTRESULT way=direct result=OK registered [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 4710): registered result=0`
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **P5b_no_earphone**
  - `TESTRESULT way=direct result=OK cleared device=없음`
- **P6_helper_after_aa**
  - `helper: started uid=2000 port=47231 version=4`
  - `slot: register type=22 result=-1`
  - `slot: register type=3 result=-1`
  - `slot: register type=4 result=-1`
  - `slot: register type=11 result=-1`
  - `slot: register type=8 result=-1`
  - `slot: register type=26 result=-1`
  - `helper: slots=`
  - `helper: apply OK cleared device=없음`
  - `helper: apply OK registered [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) registered_[10216,_10217]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10216,_10217]@2|`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **P7_helper_then_aa_restarted**
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10216,_10217]@2|`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 5138): registered result=0`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) unchanged_[10216,_10217]@2|`
  - `TESTRESULT verify routed=2 want=2`
- **P7b_helper_down_fallback**
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK registered [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 5499): registered result=0`
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **Q1_aa_no_earphone**
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **Q2_earphone_after_aa**
  - `helper: sim connected=true`
  - `TESTRESULT sim on=true reply=OK sim true`
  - `slot: update type=2 active=true result=0`
  - `helper: apply OK slot type=2 device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) slot_type=2`
  - `TESTRESULT verify routed=2 want=2`
- **Q3_earphone_removed**
  - `helper: sim connected=false`
  - `TESTRESULT sim on=false reply=OK sim false`
  - `slot: update type=2 active=false result=0`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT reregister OK 없음 cleared`
  - `TESTRESULT verify-after-reregister routed=25`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **Q4_earphone_again**
  - `helper: sim connected=true`
  - `TESTRESULT sim on=true reply=OK sim true`
  - `slot: update type=2 active=true result=0`
  - `helper: apply OK slot type=2 device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) slot_type=2`
  - `TESTRESULT verify routed=2 want=2`
- **T1_inhelper_aa_no_earphone**
  - `helper: fakeaa registered`
  - `helper: fakeaa on`
  - `TESTRESULT fakeaa on result=OK on`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT reregister OK 없음 cleared`
  - `TESTRESULT verify-after-reregister routed=25`
  - `TESTRESULT verify=aa_first`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **T1b_diag_order**
  - `TESTRESULT diagmix order=R:SPEAKER,L:REMOTE_SUBMIX aaFirst=true`
  - `helper: started uid=2000 port=47231 version=4 test¶13:18:16 slot: register type=2 result=0¶13:18:16 helper: slots=2¶13:18:16 helper: ready¶13:18:16 helper: apply OK cleared device=없음¶13:18:44 helper: sim connected=true¶13:18:44 slot: update type=2 active=true result=0¶13:18:44 helper: apply OK slot type=2 device=폰 스피커(테스트)¶13:18:58 helper: sim connected=false¶13:18:58 slot: update type=2 active=false result=0¶13:18:58 helper: apply OK cleared device=없음¶13:19:12 helper: sim connected=true¶13:19:12 slot: update type=2 active=true result=0¶13:19:12 helper: apply OK slot type=2 device=폰 스피커(테스트)¶13:19:28 helper: sim connected=false¶13:19:28 slot: update type=2 active=false result=0¶13:19:28 helper: apply OK cleared device=없음¶13:19:34 helper: fakeaa registered¶13:19:35 helper: fakeaa on¶`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT verify=aa_first`
- **T1c_players**
  - `TESTRESULT players ok=true 1000:13:1:-1 10218:1:2:25 10184:13:1:-1 10217:1:2:25`
- **T2_earphone_after_inhelper_aa**
  - `helper: sim connected=true`
  - `TESTRESULT sim on=true reply=OK sim true`
  - `slot: update type=2 active=true result=0`
  - `helper: apply OK slot type=2 device=폰 스피커(테스트)`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) slot_type=2`
  - `TESTRESULT verify routed=2 want=2`
- **T3_inhelper_aa_off**
  - `helper: fakeaa off`
  - `TESTRESULT fakeaa off result=OK off`
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) slot_type=2`
  - `TESTRESULT verify routed=2 want=2`
- **T4_check_screen**
  - `helper: sim connected=false`
  - `TESTRESULT sim on=false reply=OK sim false`
  - `slot: update type=2 active=false result=0`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT earphonetest state=INTRO`
  - `TESTRESULT earphonetest state=CHECK`
  - `TESTRESULT earphonetest state=PREPARE`
  - `helper: fakeaa registered`
  - `helper: fakeaa on`
  - `TESTRESULT earphonetest state=PLUG`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=25 want=2`
- **P8_tone**
  - `TESTRESULT tone routed=2`
  - `TESTRESULT way=helper ensure=FAIL not paired`
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
- **Q0_standby_setup**
  - `TESTRESULT disabled`
  - `helper: started uid=2000 port=47231 version=4 test`
  - `slot: register type=2 result=0`
  - `helper: slots=2`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT way=helper result=OK 없음 cleared`
  - `TESTRESULT verify routed=2 want=2`
  - `FAKEAA  ( 5665): registered result=0`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=25 want=2`
  - `TESTRESULT reregister OK 없음 cleared`
  - `TESTRESULT verify-after-reregister routed=25`
  - `TESTRESULT verify=aa_first`
- **T0_inhelper_setup**
  - `TESTRESULT way=helper result=OK 폰_스피커(테스트) slot_type=2`
  - `TESTRESULT verify routed=2 want=2`
  - `helper: sim connected=false`
  - `TESTRESULT sim on=false reply=OK sim false`
  - `slot: update type=2 active=false result=0`
  - `helper: apply OK cleared device=없음`
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=2 want=2`
- **P9_screens**
  - `TESTRESULT way=helper result=OK 없음 unchanged_[10216,_10217]@none`
  - `TESTRESULT verify routed=2 want=2`
  - `probe: OK registered [10216]@2|`
  - `slot: register type=22 result=-1`
  - `slot: register type=3 result=-1`
  - `slot: register type=4 result=-1`
  - `slot: register type=11 result=-1`
  - `slot: register type=8 result=-1`
  - `slot: register type=26 result=-1`
  - `TESTRESULT way=direct result=OK registered [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`
  - `TESTRESULT way=direct result=OK unchanged [10216, 10217]@2| device=폰 스피커(테스트)`
  - `TESTRESULT verify routed=2 want=2`

</details>

