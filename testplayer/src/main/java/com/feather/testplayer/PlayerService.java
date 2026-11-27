package com.feather.testplayer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * 테스트용 플레이어 (스포티파이 역할). 소리를 계속 내면서 소리가 어느 기기로 가는지 기록함.
 * P: 계속 재생 중인 트랙(이미 재생 중인 소리가 옮겨 가는지 확인)
 * R: 6초마다 새로 만드는 트랙(새로 재생을 시작한 소리가 어디로 가는지 확인)
 */
public class PlayerService extends Service {
    private static final String TAG = "ERTEST";
    private volatile boolean running;

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationChannel ch = new NotificationChannel("p", "player", NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = new Notification.Builder(this, "p")
                .setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("test player").build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(1, n);
        }
        if (intent != null && "stop".equals(intent.getStringExtra("cmd"))) {
            running = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!running) {
            running = true;
            new Thread(this::persistent, "P").start();
            new Thread(this::recreating, "R").start();
        }
        return START_STICKY;
    }

    private AudioTrack newTrack() {
        int rate = 48000;
        return new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(rate * 2 * 2 / 5)
                .build();
    }

    private short[] chunk(double freq, long[] phase) {
        short[] buf = new short[4800 * 2];
        for (int i = 0; i < 4800; i++) {
            short v = (short) (Math.sin(2 * Math.PI * freq * phase[0]++ / 48000.0) * 3000);
            buf[2 * i] = v;
            buf[2 * i + 1] = v;
        }
        return buf;
    }

    private void log(String track, AudioTrack t) {
        AudioDeviceInfo d = t.getRoutedDevice();
        Log.i(TAG, "ROUTE pkg=" + getPackageName() + " track=" + track + " type=" + (d == null ? -1 : d.getType()));
    }

    private void persistent() {
        AudioTrack t = newTrack();
        t.play();
        long[] phase = {0};
        long lastLog = 0;
        while (running) {
            short[] b = chunk(440, phase);
            t.write(b, 0, b.length);
            if (System.currentTimeMillis() - lastLog > 2000) {
                lastLog = System.currentTimeMillis();
                log("P", t);
            }
        }
        t.release();
    }

    private void recreating() {
        long[] phase = {0};
        while (running) {
            AudioTrack t = newTrack();
            t.play();
            for (int i = 0; i < 10 && running; i++) {
                short[] b = chunk(660, phase);
                t.write(b, 0, b.length);
                if (i == 8) log("R", t);
            }
            t.release();
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
