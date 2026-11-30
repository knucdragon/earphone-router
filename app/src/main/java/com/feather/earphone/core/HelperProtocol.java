package com.feather.earphone.core;

/**
 * 앱 ↔ 권한 서버 통신 규칙 (127.0.0.1 TCP, 한 줄 명령).
 * <pre>
 * AUTH &lt;token&gt;            → OK | DENIED
 * PING                    → PONG &lt;version&gt; &lt;active 0|1&gt; &lt;마지막 결과&gt;
 * SET &lt;mode&gt; &lt;excludedBt|-&gt; &lt;uid,uid|-&gt; → OK|FAIL &lt;내용&gt;
 * REAPPLY                 → OK|FAIL (규칙을 지웠다가 새로 등록. 오토보다 뒤로 밀렸을 때 씀)
 * FAKEAA 0|1              → OK on|off / FAIL (점검용 오토 흉내. 60초 안에 다시 1을 보내야 유지)
 * STOP                    → BYE (규칙 지우고 종료)
 * </pre>
 */
public final class HelperProtocol {
    /** 권한 서버 코드가 바뀌면 올림. 앱이 버전이 다르면 서버를 다시 띄움. */
    public static final int VERSION = 4;

    private HelperProtocol() {}
}
