package io.yooseemod.extension;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Self-check without a test framework. From extensions/extension/src run:
 * javac -d /tmp/ttspcm {main,test}/java/io/yooseemod/extension/TtsPcm*.java && java -cp /tmp/ttspcm io.yooseemod.extension.TtsPcmCheck
 */
final class TtsPcmCheck {
    public static void main(String[] args) throws Exception {
        for (int declared : new int[]{24000 * 2, 0, -1}) { // real size, then header placeholders
            TtsPcm pcm = TtsPcm.parseWav(wav(24000, 1, 24000, declared));
            check(pcm.sampleRate == 24000 && pcm.samples.length == 24000, "parsed length");
            ByteBuffer out = ByteBuffer.wrap(pcm.convert(8000, 1)).order(ByteOrder.LITTLE_ENDIAN);
            check(out.capacity() == (8000 + 2 * 3200) * 2, "1 s plus padding");
            check(out.getShort(0) == 0 && out.getShort(out.capacity() - 2) == 0, "silent ends");
            check(out.getShort((3200 + 4000) * 2) == 1000, "level kept");
        }
        check(TtsPcm.parseWav(wav(22050, 2, 22050, 22050 * 4)).convert(16000, 2).length
                == (16000 + 2 * 6400) * 4, "stereo, fractional ratio");
        check(TtsPcm.parseWav(wav(8000, 1, 800, 1600)).convert(16000, 1).length
                == (1600 + 2 * 6400) * 2, "upsampling");
        for (int hz : new int[]{0, 110, 220}) {
            byte[] tone = wav(24000, 1, 24000, 48000);
            ByteBuffer samples = ByteBuffer.wrap(tone).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < 24000; i++) { // 0 is silence; the second harmonic is louder, as in real voices
                double phase = 2 * Math.PI * hz * i / 24000;
                samples.putShort(54 + i * 2, (short) (3000 * Math.sin(phase) + 6000 * Math.sin(2 * phase)));
            }
            check(Math.abs(TtsPcm.parseWav(tone).pitch() - hz) < 5, "pitch of " + hz + " Hz");
        }
        for (byte[] bad : new byte[][]{{}, new byte[64], wav(8000, 1, 0, 0)}) {
            try {
                TtsPcm.parseWav(bad);
            } catch (IOException expected) {
                continue;
            }
            throw new AssertionError("bad file accepted");
        }
        System.out.println("OK");
    }

    private static byte[] wav(int rate, int channels, int frames, int declaredSize) {
        ByteBuffer b = ByteBuffer.allocate(54 + frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(0).put("WAVE".getBytes());
        b.put("LIST".getBytes()).putInt(1).putShort((short) 0); // odd-sized chunk plus its pad byte
        b.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) channels).putInt(rate)
                .putInt(rate * channels * 2).putShort((short) (channels * 2)).putShort((short) 16);
        b.put("data".getBytes()).putInt(declaredSize);
        while (b.hasRemaining()) {
            b.putShort((short) 1000);
        }
        return b.array();
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
