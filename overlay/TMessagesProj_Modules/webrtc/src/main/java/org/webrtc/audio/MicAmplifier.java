/*
 * Amplifier for Telegram Android — microphone post-processing.
 *
 * Every PCM16 chunk recorded by the call's audio device module goes through
 * WebRtcAudioRecord -> MicAmplifier.process() -> native dataIsRecorded().
 * So whatever this class does to the samples is exactly what the other
 * participants of a voice/video call hear. No native code is involved.
 *
 * The buffer is written through absolute get/put calls on the ByteBuffer
 * itself, so it works whether the recorder's buffer is direct (the native
 * side reads that very memory) or array backed.
 */
package org.webrtc.audio;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class MicAmplifier {

    /** Range of the master gain slider, linear. */
    public static final float GAIN_MIN = 0.25f;
    public static final float GAIN_MAX = 4.00f;
    /** Range of the bass slider, in dB. */
    public static final float BASS_MIN_DB = -12f;
    public static final float BASS_MAX_DB = 18f;

    private static final float SMOOTHING = 0.35f;
    private static final float BASS_CUTOFF_HZ = 200f;
    private static final float COMP_THRESHOLD = 0.25f;

    private static volatile boolean enabled;
    private static volatile float targetGain = 1f;
    private static volatile float targetBassDb = 0f;
    private static volatile float targetLoudness = 0f;
    private static volatile boolean resetRequested = true;

    /** Last processed peak, 0..1, decaying. Read by the UI meter. */
    private static volatile float peakLevel;

    // Runtime state, only touched on the recorder thread.
    private static float curGain = 1f;
    private static float curBassDb = 0f;
    private static float curLoudness = 0f;
    private static final float[] lowPass = new float[2];
    private static final float[] envelope = new float[2];

    private MicAmplifier() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        if (value && !enabled) {
            resetRequested = true;
        }
        enabled = value;
        if (!value) {
            peakLevel = 0f;
        }
    }

    public static float getGain() {
        return targetGain;
    }

    public static void setGain(float gain) {
        if (gain < GAIN_MIN) {
            gain = GAIN_MIN;
        } else if (gain > GAIN_MAX) {
            gain = GAIN_MAX;
        }
        targetGain = gain;
    }

    public static float getBass() {
        return targetBassDb;
    }

    public static void setBass(float db) {
        if (db < BASS_MIN_DB) {
            db = BASS_MIN_DB;
        } else if (db > BASS_MAX_DB) {
            db = BASS_MAX_DB;
        }
        targetBassDb = db;
    }

    public static float getLoudness() {
        return targetLoudness;
    }

    /** 0 = off, 1 = maximum compression + makeup gain. */
    public static void setLoudness(float value) {
        if (value < 0f) {
            value = 0f;
        } else if (value > 1f) {
            value = 1f;
        }
        targetLoudness = value;
    }

    public static float getPeakLevel() {
        return peakLevel;
    }

    /**
     * Processes one recorded chunk in place, before it is handed to the engine.
     *
     * @param buffer     PCM16 buffer holding the recorded samples
     * @param length     number of valid bytes at the start of the buffer
     * @param channels   1 (mono) or 2 (stereo); anything else is clamped
     * @param sampleRate sample rate of the chunk in Hz
     */
    public static void process(ByteBuffer buffer, int length, int channels, int sampleRate) {
        if (!enabled || buffer == null || length < 4) {
            return;
        }
        final int capacity = buffer.capacity();
        int end = length & ~1;
        if (end > capacity) {
            end = capacity & ~1;
        }
        if (end < 4) {
            return;
        }
        if (resetRequested) {
            resetRequested = false;
            curGain = targetGain;
            curBassDb = targetBassDb;
            curLoudness = targetLoudness;
            lowPass[0] = 0f;
            lowPass[1] = 0f;
            envelope[0] = 0f;
            envelope[1] = 0f;
        }

        final int ch = channels < 1 ? 1 : (channels > 2 ? 2 : channels);
        final int rate = sampleRate < 8000 ? 8000 : sampleRate;
        buffer.order(ByteOrder.LITTLE_ENDIAN);

        curGain += (targetGain - curGain) * SMOOTHING;
        curBassDb += (targetBassDb - curBassDb) * SMOOTHING;
        curLoudness += (targetLoudness - curLoudness) * SMOOTHING;

        final float bassAmount = (float) Math.pow(10.0, curBassDb / 20.0) - 1f;
        final float lpCoeff = (float) (1.0 - Math.exp(-2.0 * Math.PI * BASS_CUTOFF_HZ / rate));
        final boolean compressing = curLoudness > 0.01f;
        final float invRatio = 1f / (1f + 5f * curLoudness);
        final float makeup = 1f + 2.0f * curLoudness;

        int i = 0;
        float max = 0f;
        while (i + 1 < end) {
            for (int c = 0; c < ch && i + 1 < end; c++) {
                final int s = buffer.getShort(i);

                float x = s * (1f / 32768f);

                // Bass: one pole low shelf.
                lowPass[c] += lpCoeff * (x - lowPass[c]);
                float y = x + bassAmount * lowPass[c];

                // Master gain.
                y *= curGain;

                // Loudness: peak compressor with soft attack/release, then makeup gain.
                if (compressing) {
                    final float a = y < 0f ? -y : y;
                    float e = envelope[c];
                    e += (a > e ? 0.30f : 0.03f) * (a - e);
                    envelope[c] = e;
                    if (e > COMP_THRESHOLD) {
                        y *= (COMP_THRESHOLD + (e - COMP_THRESHOLD) * invRatio) / e;
                    }
                    y *= makeup;
                }

                // Soft limiter: never clips, keeps a big boost from distorting.
                if (y > 0.7f) {
                    y = 0.7f + 0.3f * (float) Math.tanh((y - 0.7f) / 0.3f);
                } else if (y < -0.7f) {
                    y = -0.7f - 0.3f * (float) Math.tanh((-y - 0.7f) / 0.3f);
                }

                final float ay = y < 0f ? -y : y;
                if (ay > max) {
                    max = ay;
                }

                int out = (int) (y * 32767f);
                if (out > 32767) {
                    out = 32767;
                } else if (out < -32768) {
                    out = -32768;
                }
                buffer.putShort(i, (short) out);
                i += 2;
            }
        }

        final float previous = peakLevel;
        peakLevel = max > previous ? max : previous * 0.80f;
    }
}
