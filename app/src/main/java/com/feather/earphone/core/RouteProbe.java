package com.feather.earphone.core;

import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** 이 앱에서 소리 없는 짧은 소리를 내 보고 실제로 어느 기기로 나가는지 확인 (고른 앱과 같은 규칙을 탐) */
public final class RouteProbe {
    private RouteProbe() {
    }

    /** @return 나간 기기 종류(AudioDeviceInfo.TYPE_*), 모르면 -1 */
    public static int probe() {
        int rate = 48000;
        // 막 연결된 블루투스는 출력이 깨어나는 데 시간이 걸려서 넉넉히 2초짜리 무음으로 재고, 최대 1.6초 기다림
        short[] silence = new short[rate * 2];
        AudioTrack t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(silence.length * 2)
                .build();
        int type = -1;
        try {
            t.write(silence, 0, silence.length);
            t.play();
            for (int i = 0; i < 16 && type == -1; i++) {
                Thread.sleep(100);
                AudioDeviceInfo d = t.getRoutedDevice();
                if (d != null) type = d.getType();
            }
        } catch (Exception e) {
            L.w("probe route failed", e);
        } finally {
            t.release();
        }
        return type;
    }
}
