#!/usr/bin/env python3
"""에뮬레이터 테스트 로그를 읽어 단계별 결과표(마크다운)를 만듦.

사용: summarize.py <결과 폴더> [API]   또는   summarize.py <여러 test-apiNN 폴더가 든 상위 폴더>
"""
import os
import re
import sys

A = "com.feather.testplayer.a"
B = "com.feather.testplayer.b"
NAMES = {2: "폰 스피커", 25: "가짜 오토(REMOTE_SUBMIX)", -1: "없음"}

# 단계별 기대값: (A 새 소리, B 새 소리, 앱이 남겨야 할 기록)
EXPECT = {
    "P0_baseline": (2, 2, None),
    "P1_fake_android_auto": (25, 25, None),
    "P2_direct_after_aa": (25, 25, "verify=aa_first"),
    "P3_direct_then_aa_restarted": (2, 25, "verify routed=2"),
    "P4_direct_stopped": (25, 25, None),
    "P5_earphone_first_then_aa": (2, 25, None),
    "P5b_no_earphone": (25, 25, "result=OK cleared"),
    "P6_helper_after_aa": (25, 25, "verify=aa_first"),
    "P7_helper_then_aa_restarted": (2, 25, "verify routed=2"),
    "P7b_helper_down_fallback": (2, 25, "ensure=FAIL"),
    "Q1_aa_no_earphone": (25, 25, None),
    "Q2_earphone_after_aa": (2, 25, "active=true result=0"),
    "Q3_earphone_removed": (25, 25, "active=false result=0"),
    "Q4_earphone_again": (2, 25, "active=true result=0"),
    "T1_inhelper_aa_no_earphone": (25, 25, "fakeaa on result=OK on"),
    "T1b_diag_order": (25, 25, "diagmix order=R:"),
    "T1c_players": (25, 25, "players ok=true"),
    "T1d_usb_off_alert": (25, 25, "alert posted=yes"),
    "T2_earphone_after_inhelper_aa": (2, 25, None),
    "T3_inhelper_aa_off": (2, 2, "fakeaa off result=OK off"),
    "T4_check_screen": (25, 25, "earphonetest state=PLUG"),
}
DESC = {
    "P0_baseline": "기본 상태 (오토 없음)",
    "P1_fake_android_auto": "가짜 오토가 미디어 소리 전체를 가로챔",
    "P2_direct_after_aa": "[앱 권한] 오토가 먼저 연결된 뒤 켬 → 적용 안 됨을 앱이 감지·안내",
    "P3_direct_then_aa_restarted": "[앱 권한] 오토 다시 연결 → 자동 적용",
    "P4_direct_stopped": "끄면 원래대로 오토로 돌아감",
    "P5_earphone_first_then_aa": "[자동 선택] 이어폰 먼저, 그다음 오토 연결 (흔한 순서)",
    "P5b_no_earphone": "이어폰이 없으면 고른 앱도 차(오토)로 나감",
    "P6_helper_after_aa": "[무선 디버깅] 오토가 먼저 연결된 뒤 켬 → 감지·안내",
    "P7_helper_then_aa_restarted": "[무선 디버깅] 오토 다시 연결 → 자동 적용",
    "P7b_helper_down_fallback": "[무선 디버깅] 권한 서버가 꺼져 있으면 기본 방식으로 대신 동작",
    "Q1_aa_no_earphone": "[대기 규칙] 오토 연결, 이어폰 없음 → 고른 앱도 차로",
    "Q2_earphone_after_aa": "[대기 규칙] 오토 연결 뒤에 이어폰 연결 → 자동으로 이어폰",
    "Q3_earphone_removed": "[대기 규칙] 이어폰 분리 → 다시 차로",
    "Q4_earphone_again": "[대기 규칙] 이어폰 다시 연결 → 다시 이어폰",
    "T1_inhelper_aa_no_earphone": "[점검 기능] 권한 서버 안의 오토 흉내가 소리를 가로챔",
    "T1b_diag_order": "[원인 기록] 시스템 규칙 순서를 읽음 (대기 규칙이 오토 흉내보다 앞)",
    "T1c_players": "[실제 소리 확인] 재생 중인 앱 소리와 나가는 기기를 읽음",
    "T1d_usb_off_alert": "[알림] USB 디버깅이 꺼지면 바로 알림 → 다시 켜면 권한 서버 복구",
    "T2_earphone_after_inhelper_aa": "[점검 기능] 오토 흉내 켠 뒤 이어폰 연결 → 이어폰",
    "T3_inhelper_aa_off": "[점검 기능] 오토 흉내를 끄면 원래대로",
    "T4_check_screen": "[점검 기능] 점검 화면이 오토 흉내를 켜고 '이어폰을 꽂아 주세요'까지 진행",
}


def name(t):
    if t is None:
        return "기록 없음"
    return NAMES.get(t, str(t))


def parse(path):
    phase = None
    route = {}
    notes = {}
    with open(path, errors="replace") as f:
        for line in f:
            m = re.search(r"ERPHASE.*?:\s*([PQT]\d+\w*)", line)
            if m:
                phase = m.group(1)
                route.setdefault(phase, {})
                notes.setdefault(phase, [])
                continue
            if phase is None:
                continue
            m = re.search(r"ROUTE pkg=(\S+) track=(\w) type=(-?\d+)", line)
            if m:
                route[phase].setdefault((m.group(1), m.group(2)), []).append(int(m.group(3)))
                continue
            m = re.search(r"(TESTRESULT .*|FAKEAA.*registered.*|helper: (started|apply|slots|sim|cgroup|fakeaa).*|slot: .*|probe: .*)", line)
            if m:
                notes[phase].append(m.group(1).strip())
    return route, notes


def last(vals):
    return vals[-1] if vals else None


def report(folder, api):
    log = os.path.join(folder, "logcat.txt")
    out = []
    ver = ""
    vf = os.path.join(folder, "android_version.txt")
    if os.path.exists(vf):
        ver = open(vf).read().strip()
    out.append(f"## API {api} (Android {ver})")
    if not os.path.exists(log):
        out.append("로그 없음 (에뮬레이터 실행 실패)")
        return "\n".join(out), None
    route, notes = parse(log)
    out.append("")
    out.append("| 단계 | 내용 | A(고른 앱) 새 소리 | A 재생 중 소리 | B(다른 앱) | 앱 감지 | 결과 |")
    out.append("|---|---|---|---|---|---|---|")
    passed = {}
    for ph, (ea, eb, note) in EXPECT.items():
        desc = DESC[ph]
        if ph == "T1b_diag_order" and api.isdigit() and int(api) < 35:
            desc += " (안드로이드 14: 대기 규칙 없음 → 오토 흉내만)"
            ea, eb, note = 25, 25, "diagmix order=L:"
        elif ph == "T4_check_screen" and api.isdigit() and int(api) < 35:
            desc += " (안드로이드 14: '15 이상에서만 돼요' 안내)"
            ea, eb, note = 2, 2, "earphonetest state=UNSUPPORTED"
        elif (ph.startswith("Q") or ph == "T2_earphone_after_inhelper_aa") and api.isdigit() and int(api) < 35:
            # 안드로이드 14에는 규칙 내용 바꾸기 기능이 없어서 대기 규칙이 동작하지 않음 → 안전하게 차로 유지돼야 함
            if ea == 2:
                desc += " (안드로이드 14 미지원 → 차로 유지)"
            ea, eb, note = 25, 25, None
        r = route.get(ph, {})
        ar, ap, br = last(r.get((A, "R"), [])), last(r.get((A, "P"), [])), last(r.get((B, "R"), []))
        noted = note is None or any(note in x for x in notes.get(ph, []))
        ok = ar == ea and br == eb and noted
        passed[ph] = ok
        nt = "-" if note is None else ("맞음" if noted else "없음")
        out.append(f"| {ph.split('_')[0]} | {desc} | {name(ar)} | {name(ap)} | {name(br)} | {nt} | {'통과' if ok else '실패'} |")
    cg = os.path.join(folder, "cgroup.txt")
    if os.path.exists(cg):
        txt = open(cg, errors="replace").read()
        m = re.search(r"adbd_pid=(\d+)", txt)
        helper_part = txt.split("--- helper")[-1].split("--- adbd")[0] if "--- helper" in txt else ""
        ok = bool(helper_part.strip()) and not (m and f"pid_{m.group(1)}" in helper_part)
        # 참고용: 일반 폰에서는 셸이 묶음을 못 바꿈 → USB 디버깅을 켜 두는 방식으로 유지 (합격 여부와 무관)
        out.append("")
        out.append(f"참고: 권한 서버 cgroup 이동 {'됨' if ok else '안 됨 (USB 디버깅을 켜 둬서 유지)'}")
    out.append("")
    out.append("<details><summary>단계별 기록</summary>\n")
    for ph in list(EXPECT) + ["P8_tone", "Q0_standby_setup", "T0_inhelper_setup", "P9_screens"]:
        n = notes.get(ph, [])
        if n:
            out.append(f"- **{ph}**")
            for x in n[:16]:
                out.append(f"  - `{x}`")
    out.append("\n</details>")
    return "\n".join(out), passed


def main():
    folder = sys.argv[1]
    if len(sys.argv) > 2:
        print(report(folder, sys.argv[2])[0])
        return
    parts = ["# 에뮬레이터 테스트 결과", ""]
    for d in sorted(os.listdir(folder)):
        m = re.match(r"test-api(\d+)", d)
        if m:
            parts.append(report(os.path.join(folder, d), m.group(1))[0])
            parts.append("")
    print("\n".join(parts))


if __name__ == "__main__":
    main()
