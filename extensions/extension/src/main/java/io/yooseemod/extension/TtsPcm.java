package io.yooseemod.extension;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 16-bit WAV speech decoded to mono samples and converted to the microphone's format. */
final class TtsPcm {
    private static final int SILENCE_MS = 400;

    final int sampleRate;
    final short[] samples;

    private TtsPcm(int sampleRate, short[] samples) {
        this.sampleRate = sampleRate;
        this.samples = samples;
    }

    static TtsPcm parseWav(byte[] wav) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        if (wav.length < 12 || in.getInt(0) != 0x46464952 || in.getInt(8) != 0x45564157) {
            throw new IOException("Not a WAV file");
        }
        int channels = 0;
        int rate = 0;
        for (long at = 12; at + 8 <= wav.length; ) {
            int id = in.getInt((int) at);
            long size = in.getInt((int) at + 4) & 0xFFFFFFFFL;
            int body = (int) at + 8;
            if (id == 0x20746d66 && size >= 16 && body + 16 <= wav.length) { // "fmt "
                channels = in.getShort(body + 2);
                rate = in.getInt(body + 4);
                if (in.getShort(body + 14) != 16 || channels < 1 || rate < 1) {
                    throw new IOException("Unsupported WAV format");
                }
            } else if (id == 0x61746164 && channels > 0) { // "data"
                // Some engines leave a placeholder size in the header, so trust the file length.
                int bytes = (int) Math.min(size == 0 ? Long.MAX_VALUE : size, wav.length - body);
                short[] mono = new short[bytes / 2 / channels];
                for (int i = 0; i < mono.length; i++) {
                    int sum = 0;
                    for (int c = 0; c < channels; c++) {
                        sum += in.getShort(body + (i * channels + c) * 2);
                    }
                    mono[i] = (short) (sum / channels);
                }
                if (mono.length == 0) {
                    throw new IOException("Empty WAV file");
                }
                return new TtsPcm(rate, mono);
            }
            at = body + size + (size & 1);
        }
        throw new IOException("No audio in WAV file");
    }

    /** Resamples to little-endian 16-bit PCM, with silence on both ends so no word is clipped. */
    byte[] convert(int outRate, int channels) {
        int pad = outRate * SILENCE_MS / 1000;
        int frames = (int) ((long) samples.length * outRate / sampleRate);
        ByteBuffer out = ByteBuffer.allocate((frames + 2 * pad) * channels * 2).order(ByteOrder.LITTLE_ENDIAN);
        out.position(pad * channels * 2);
        for (int i = 0; i < frames; i++) {
            // shortcut: averaging is a rough low-pass, use a real filter if the speech sounds harsh.
            int from = (int) ((long) i * sampleRate / outRate);
            int to = Math.max(from + 1, (int) ((i + 1L) * sampleRate / outRate));
            long sum = 0;
            for (int j = from; j < to; j++) {
                sum += samples[j];
            }
            short sample = (short) (sum / (to - from));
            for (int c = 0; c < channels; c++) {
                out.putShort(sample);
            }
        }
        return out.array();
    }
}
