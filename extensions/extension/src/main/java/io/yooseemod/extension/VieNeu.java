package io.yooseemod.extension;

import static io.yooseemod.extension.YooseeModSettings.tr;

import android.content.Context;
import android.widget.Toast;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxTensorLike;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/**
 * Vietnamese voices of VieNeu-TTS v3 Nano (https://github.com/pnnbao97/VieNeu-TTS) that run on the phone.
 * The voice pack is downloaded when the user asks for it, see tools/vieneu/build_voice_pack.py.
 * Public because the patched ONNX Runtime calls {@link #loadLibrary}.
 */
public final class VieNeu {
    static final int SIZE_MB = 72;
    private static final String PACK_URL =
            "https://github.com/longhangoc/yoosee-morphe-patches/releases/download/voice-data-1/vieneu-1.zip";
    private static final String PACK_SHA256 = "f104533112cbd9b4d412ce939d266e26b95a4e09546bcd032e530f88dfaf29f4";
    private static final long PACK_SIZE = 75_111_865;

    private static final int SAMPLE_RATE = 24_000;
    private static final int CHANNELS = 144;
    private static final float FRAMES_PER_SECOND = 15.625f;
    private static final float MAX_SECONDS = 15;
    private static final int MAX_PIECE = 140;
    private static final int STEPS = 8;
    private static final float GUIDANCE = 3;
    private static final int SPEAKER = 192;
    private static final long[] STYLE_SHAPE = {1, 50, 256};
    private static final int START = 1;
    private static final int END = 2;

    /** Speech is created one at a time, in order. */
    static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    /** Percent downloaded, or -1 when nothing is being downloaded. */
    static volatile int progress = -1;
    /** Called on the main thread when the download moves on or ends. */
    static Runnable onProgress;

    private static File libraries;
    /** Only used by WORKER. */
    private static VieNeu loaded;

    private final OrtEnvironment environment = OrtEnvironment.getEnvironment();
    private final OrtSession text;
    private final OrtSession duration;
    private final OrtSession vector;
    private final OrtSession decoder;
    private final File folder;
    private final String words;
    private final Map<Character, Long> vocabulary = new HashMap<>();
    private final Random random = new Random();

    private VieNeu(File folder) throws IOException, OrtException {
        this.folder = folder;
        words = read(new File(folder, "words.txt"));
        String[] symbols = read(new File(folder, "vocab.txt")).split("\n", -1);
        for (int i = 0; i < symbols.length; i++) {
            if (!symbols[i].isEmpty()) {
                vocabulary.put(symbols[i].charAt(0), (long) i);
            }
        }
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        options.setIntraOpNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)));
        text = environment.createSession(path("text_encoder.onnx"), options);
        duration = environment.createSession(path("duration_predictor.onnx"), options);
        vector = environment.createSession(path("vector_estimator.onnx"), options);
        decoder = environment.createSession(path("codec_decoder.onnx"), options);
    }

    private String path(String name) {
        return new File(folder, name).getPath();
    }

    private static String read(File file) throws IOException {
        return new String(CameraTts.readFile(file), StandardCharsets.UTF_8);
    }

    /** The pack has native libraries for 64-bit ARM only, which is what nearly every phone is. */
    static boolean isSupported() {
        return "aarch64".equals(System.getProperty("os.arch"));
    }

    private static File folder(Context context) {
        return new File(context.getNoBackupFilesDir(), "morphe_vieneu_1");
    }

    /** Lines of "name<tab>female" or "name<tab>male", empty when the pack is not downloaded. */
    static List<String> voices(Context context) {
        try {
            File list = new File(folder(context), "voices.txt");
            return isSupported() && list.exists() ? Arrays.asList(read(list).split("\n")) : new ArrayList<>();
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    /** Called by the code that the patch puts in place of System.loadLibrary in ONNX Runtime. */
    @SuppressWarnings("unused")
    public static void loadLibrary(String name) {
        System.load(new File(libraries, "libonnxruntime.so").getPath());
        System.load(new File(libraries, "lib" + name + ".so").getPath());
    }

    static void download(Context activity) {
        if (progress >= 0) {
            return;
        }
        progress = 0;
        Context context = activity.getApplicationContext();
        String failed = tr(activity, "Không tải được giọng đọc. Hãy kiểm tra mạng và bộ nhớ trống rồi thử lại.",
                "Could not download the voices. Check the connection and free space, then try again.");
        new Thread(() -> {
            File target = folder(context);
            File unpacked = new File(target.getPath() + ".tmp");
            File pack = new File(target.getPath() + ".zip");
            boolean done = false;
            try {
                delete(unpacked);
                fetch(pack);
                unpack(pack, unpacked);
                done = unpacked.renameTo(target);
            } catch (Exception e) {
                android.util.Log.e("MorpheTts", "Cannot download voices", e);
            }
            pack.delete();
            delete(unpacked);
            boolean success = done;
            CameraTts.MAIN.post(() -> {
                progress = -1;
                if (!success) {
                    Toast.makeText(context, failed, Toast.LENGTH_LONG).show();
                }
                notifyProgress();
            });
        }).start();
    }

    private static void notifyProgress() {
        if (onProgress != null) {
            onProgress.run();
        }
    }

    // shortcut: a broken download starts over, resume it with a Range request if users on slow networks complain.
    private static void fetch(File pack) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(PACK_URL).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(pack)) {
            byte[] buffer = new byte[65_536];
            long total = 0;
            for (int count; (count = in.read(buffer)) > 0; ) {
                digest.update(buffer, 0, count);
                out.write(buffer, 0, count);
                total += count;
                int percent = (int) Math.min(99, total * 100 / PACK_SIZE);
                if (percent > progress) {
                    progress = percent;
                    CameraTts.MAIN.post(VieNeu::notifyProgress);
                }
            }
        } finally {
            connection.disconnect();
        }
        StringBuilder hash = new StringBuilder();
        for (byte b : digest.digest()) {
            hash.append(String.format("%02x", b));
        }
        // The pack contains native code, so never use one that is not exactly the expected file.
        if (!PACK_SHA256.contentEquals(hash)) {
            throw new IOException("Unexpected voice pack " + hash);
        }
    }

    private static void unpack(File pack, File folder) throws IOException {
        if (!folder.mkdirs()) {
            throw new IOException("Cannot create " + folder);
        }
        try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(new FileInputStream(pack)))) {
            for (ZipEntry entry; (entry = in.getNextEntry()) != null; ) {
                File file = new File(folder, new File(entry.getName()).getName());
                try (OutputStream out = new FileOutputStream(file)) {
                    byte[] buffer = new byte[65_536];
                    for (int count; (count = in.read(buffer)) > 0; ) {
                        out.write(buffer, 0, count);
                    }
                }
                file.setReadOnly(); // newer Android versions refuse to load writable code
            }
        }
    }

    private static void delete(File folder) {
        File[] files = folder.listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
        folder.delete();
    }

    /** Frees the memory once the speech that was asked for is done. */
    static void release() {
        WORKER.execute(() -> {
            if (loaded == null) {
                return;
            }
            try {
                loaded.text.close();
                loaded.duration.close();
                loaded.vector.close();
                loaded.decoder.close();
            } catch (OrtException e) {
                android.util.Log.e("MorpheTts", "Cannot release voices", e);
            }
            loaded = null;
        });
    }

    /** Creates speech. Call it on WORKER. Returns null when the text has nothing to say. */
    static TtsPcm speak(Context context, int voice, String message, float rate, float pitch) throws Exception {
        if (loaded == null) {
            libraries = folder(context);
            loaded = new VieNeu(libraries);
        }
        // Played at another sample rate the pitch changes along with the speed, so speak that much slower or faster.
        float speed = rate / pitch;
        List<float[]> parts = new ArrayList<>();
        int gap = SAMPLE_RATE / 4;
        int length = -gap;
        for (String piece : VietnameseText.split(message, (int) (MAX_PIECE * Math.min(1, speed)))) {
            float[] part = loaded.infer(loaded.phonemes(piece), voice, speed);
            parts.add(part);
            length += part.length + gap;
        }
        if (parts.isEmpty()) {
            return null;
        }
        short[] samples = new short[length];
        int at = 0;
        for (float[] part : parts) {
            for (int i = 0; i < part.length; i++) {
                samples[at + i] = (short) (Math.max(-1, Math.min(1, part[i])) * Short.MAX_VALUE);
            }
            at += part.length + gap;
        }
        return new TtsPcm(Math.round(SAMPLE_RATE * pitch), samples);
    }

    String phonemes(String piece) {
        StringBuilder out = new StringBuilder();
        for (String token : piece.split(" ")) {
            String word = token.replaceAll("[,.?!]", "");
            String sound = lookUp(word);
            if (sound == null) { // spell out what is not a known word
                StringBuilder letters = new StringBuilder();
                for (char letter : word.toCharArray()) {
                    String name = lookUp(String.valueOf(letter));
                    letters.append(name == null ? "" : (letters.length() > 0 ? " " : "") + name);
                }
                sound = letters.toString();
            }
            out.append(out.length() > 0 ? " " : "").append(sound).append(token.substring(word.length()));
        }
        return out.toString();
    }

    private String lookUp(String word) {
        String line = "\n" + word + "\t";
        int at = words.indexOf(line);
        return at < 0 ? null : words.substring(at + line.length(), words.indexOf('\n', at + line.length()));
    }

    private float[] infer(String phonemes, int voice, float speed) throws Exception {
        long[] ids = new long[phonemes.length() + 2];
        int count = 0;
        ids[count++] = START;
        for (char symbol : phonemes.toCharArray()) {
            Long id = vocabulary.get(symbol);
            if (id != null) {
                ids[count++] = id;
            }
        }
        ids[count++] = END;
        try (Condition wanted = new Condition(Arrays.copyOf(ids, count), "voice" + voice + ".bin");
             Condition none = new Condition(new long[]{START, END}, "none.bin")) {
            float seconds;
            try (OrtSession.Result result = duration.run(
                    Map.of("ctx", wanted.context(), "ctx_mask", wanted.mask, "spk", wanted.speaker))) {
                seconds = Math.min(MAX_SECONDS, (float) Math.exp(first(result).get(0)) / speed);
            }
            int frames = Math.max(2, Math.round(seconds * FRAMES_PER_SECOND));
            long[] shape = {1, CHANNELS, frames};
            float[] x = new float[CHANNELS * frames];
            for (int i = 0; i < x.length; i++) {
                x[i] = (float) random.nextGaussian();
            }
            for (int step = 0; step < STEPS; step++) {
                float time = time(step);
                float[] guided = wanted.direction(x, shape, time);
                float[] unguided = none.direction(x, shape, time);
                for (int i = 0; i < x.length; i++) {
                    x[i] += (time(step + 1) - time) * (unguided[i] + GUIDANCE * (guided[i] - unguided[i]));
                }
            }
            try (OnnxTensor input = OnnxTensor.createTensor(environment, FloatBuffer.wrap(x), shape);
                 OrtSession.Result result = decoder.run(Map.of("x", input))) {
                return array(first(result));
            }
        }
    }

    /** Takes small steps first, which keeps the speech clear with half the usual steps. */
    private static float time(int step) {
        return (float) (1 - Math.cos(Math.PI / 2 * step / STEPS));
    }

    private static FloatBuffer first(OrtSession.Result result) {
        return ((OnnxTensor) result.get(0)).getFloatBuffer();
    }

    private static float[] array(FloatBuffer buffer) {
        float[] values = new float[buffer.remaining()];
        buffer.get(values);
        return values;
    }

    /** What to say and in whose voice, as the models take it. */
    private final class Condition implements AutoCloseable {
        final OnnxTensor speaker;
        final OnnxTensor style;
        final OnnxTensor mask;
        private final OrtSession.Result context;

        Condition(long[] ids, String voice) throws Exception {
            FloatBuffer values = ByteBuffer.wrap(CameraTts.readFile(new File(folder, voice)))
                    .order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
            float[] speakerValues = new float[SPEAKER];
            values.get(speakerValues);
            speaker = OnnxTensor.createTensor(environment, new float[][]{speakerValues});
            style = OnnxTensor.createTensor(environment, FloatBuffer.wrap(array(values)), STYLE_SHAPE);
            boolean[][] all = {new boolean[ids.length]};
            Arrays.fill(all[0], true);
            mask = OnnxTensor.createTensor(environment, all);
            try (OnnxTensor input = OnnxTensor.createTensor(environment, new long[][]{ids})) {
                context = text.run(Map.of("ids", input, "style", style));
            }
        }

        OnnxTensor context() {
            return (OnnxTensor) context.get(0);
        }

        float[] direction(float[] x, long[] shape, float time) throws OrtException {
            Map<String, OnnxTensorLike> inputs = new HashMap<>();
            inputs.put("ctx", context());
            inputs.put("ctx_mask", mask);
            inputs.put("spk", speaker);
            inputs.put("style", style);
            try (OnnxTensor noisy = OnnxTensor.createTensor(environment, FloatBuffer.wrap(x), shape);
                 OnnxTensor now = OnnxTensor.createTensor(environment, new float[]{time})) {
                inputs.put("x", noisy);
                inputs.put("t", now);
                try (OrtSession.Result result = vector.run(inputs)) {
                    return array(first(result));
                }
            }
        }

        @Override
        public void close() {
            context.close();
            mask.close();
            style.close();
            speaker.close();
        }
    }
}
