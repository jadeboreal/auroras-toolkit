package dev.aurora.toolkit.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;

public final class SpeakerWaterEjector {
    private static final int SAMPLE_RATE = 44_100;
    private static final int TOTAL_FRAMES = 15 * SAMPLE_RATE;
    private static final int CHUNK_FRAMES = SAMPLE_RATE / 20;
    private static final Executor AUDIO_WORKER = Executors.newSingleThreadExecutor();

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Object activeSession;

    public SpeakerWaterEjector(Context context) {
        this.context = context.getApplicationContext();
    }

    // Start and stop are called on the main thread. Each worker owns its own track.
    public void start(double frequency, Function1<? super Float, Unit> progress, Function0<Unit> finished) {
        if (activeSession != null) return;
        Object session = new Object();
        activeSession = session;
        AUDIO_WORKER.execute(() -> play(session, frequency, progress, finished));
    }

    public void stop() {
        activeSession = null;
    }

    private void play(Object session, double frequency, Function1<? super Float, Unit> progress,
                      Function0<Unit> finished) {
        if (activeSession != session) return;
        AudioTrack track = null;
        Vibrator vibrator = null;
        try {
            int minimum = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            if (minimum <= 0) throw new IllegalStateException("No PCM output buffer is available");

            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(Math.max(minimum, 2 * CHUNK_FRAMES))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            if (activeSession != session) return;
            if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                throw new IllegalStateException("PCM output did not initialize");
            }

            track.play();
            vibrator = startVibration();
            short[] chunk = new short[CHUNK_FRAMES];
            double phase = 0;
            for (int frame = 0; frame < TOTAL_FRAMES && activeSession == session; frame += chunk.length) {
                double step = 2 * Math.PI * (frequency + 12 * Math.sin(frame / (SAMPLE_RATE * 0.5))) / SAMPLE_RATE;
                for (int i = 0; i < chunk.length; i++) {
                    int sample = frame + i;
                    double gain = Math.min(1, Math.min(sample, TOTAL_FRAMES - 1 - sample) / 441.0);
                    chunk[i] = (short) (Math.sin(phase) * gain * Short.MAX_VALUE);
                    phase += step;
                }

                int offset = 0;
                long writeDeadline = SystemClock.elapsedRealtime() + 2_000;
                while (offset < chunk.length && activeSession == session) {
                    int written = track.write(chunk, offset, chunk.length - offset, AudioTrack.WRITE_NON_BLOCKING);
                    if (written < 0) throw new IllegalStateException("PCM write failed (" + written + ")");
                    if (written == 0) {
                        if (SystemClock.elapsedRealtime() >= writeDeadline) {
                            throw new IllegalStateException("PCM output stalled");
                        }
                        SystemClock.sleep(10);
                    }
                    offset += written;
                }
                if ((frame / CHUNK_FRAMES) % 2 == 0) {
                    float value = track.getPlaybackHeadPosition() / (float) TOTAL_FRAMES;
                    main.post(() -> {
                        if (activeSession == session) progress.invoke(value);
                    });
                }
            }

            long drainDeadline = SystemClock.elapsedRealtime() + 1_000;
            while (activeSession == session && track.getPlaybackHeadPosition() < TOTAL_FRAMES
                    && SystemClock.elapsedRealtime() < drainDeadline) {
                SystemClock.sleep(10);
            }
        } catch (RuntimeException error) {
            Log.w("SpeakerWaterEjector", "Playback failed", error);
        } finally {
            release(track, vibrator);
            main.post(() -> {
                if (activeSession != session) return;
                activeSession = null;
                finished.invoke();
            });
        }
    }

    @SuppressWarnings("deprecation")
    private Vibrator startVibration() {
        try {
            Vibrator vibrator;
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager manager = context.getSystemService(VibratorManager.class);
                vibrator = manager == null ? null : manager.getDefaultVibrator();
            } else {
                vibrator = context.getSystemService(Vibrator.class);
            }
            if (vibrator == null || !vibrator.hasVibrator()) return null;
            vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 400, 200, 400}, 0));
            return vibrator;
        } catch (RuntimeException error) {
            Log.w("SpeakerWaterEjector", "Haptics unavailable", error);
            return null;
        }
    }

    private static void release(AudioTrack track, Vibrator vibrator) {
        if (vibrator != null) {
            try {
                vibrator.cancel();
            } catch (RuntimeException error) {
                Log.w("SpeakerWaterEjector", "Could not stop haptics", error);
            }
        }
        if (track != null) {
            try {
                if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause();
                    track.flush();
                }
            } catch (RuntimeException error) {
                Log.w("SpeakerWaterEjector", "Could not flush PCM output", error);
            }
            try {
                track.release();
            } catch (RuntimeException error) {
                Log.w("SpeakerWaterEjector", "Could not release PCM output", error);
            }
        }
    }
}
