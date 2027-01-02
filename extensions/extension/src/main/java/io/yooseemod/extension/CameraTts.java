package io.yooseemod.extension;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioRecord;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.RandomAccessFile;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Types text, speaks it with the phone's TTS engine and sends it through the camera's own talk channel. */
@SuppressWarnings("unused")
public final class CameraTts {
    private static final int FUNCTION_TALK = 11;
    private static final int FUNCTION_TTS = 1000;
    private static final String UTTERANCE_SEND = "send";
    private static final int COLOR_TEXT = 0xE6000000;
    private static final int COLOR_FIELD = 0xFFF5F5F5;
    private static final int MAX_TEXT = 500;
    private static final long TICK_MS = 250;
    private static final long MIC_IDLE_MS = 800;
    private static final long START_TIMEOUT_MS = 15_000;
    /** A talk that opens late is still muted and closed until this long after sending. */
    private static final long LATE_START_MS = 45_000;
    private static final long SYNTHESIS_TIMEOUT_MS = 30_000;
    /** Ending the talk tells the camera to stop at once, so give it time to play what it has buffered. */
    private static final long TAIL_MS = 3_000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static WeakReference<Object> monitorFragment = new WeakReference<>(null);
    /** While set, the microphone is replaced by this speech, or by silence once the speech is over. */
    private static volatile Speech speech;

    private CameraTts() {
    }

    private static final class Speech {
        final TtsPcm source;
        final long createdAt = SystemClock.elapsedRealtime();
        volatile long lastReadAt;
        volatile boolean finished;
        volatile long finishedAt;
        boolean releasing;
        // Diagnostics of the test build.
        volatile long firstReadAt;
        volatile String mic = "";
        volatile int sentPeak = -1;
        private byte[] pcm;
        private int position;

        Speech(TtsPcm source) {
            this.source = source;
        }

        synchronized void fill(int sampleRate, int channels, byte[] buffer, int offset, int length) {
            lastReadAt = SystemClock.elapsedRealtime();
            if (pcm == null) {
                firstReadAt = lastReadAt;
                String caller = new Throwable().getStackTrace()[2].getClassName();
                mic = sampleRate + " Hz, " + channels + " ch, " + caller.substring(caller.lastIndexOf('.') + 1);
                pcm = source.convert(sampleRate, channels);
            }
            int count = Math.min(length, pcm.length - position);
            System.arraycopy(pcm, position, buffer, offset, count);
            Arrays.fill(buffer, offset + count, offset + length, (byte) 0);
            position += count;
            if (!finished && position >= pcm.length) {
                finishedAt = lastReadAt;
                finished = true;
            }
        }

        synchronized int percentRead() {
            return pcm == null ? 0 : (int) (100L * position / pcm.length);
        }
    }

    /** Replaces every AudioRecord.read([BII) of the talk feature. The real read keeps the timing. */
    public static int readMic(AudioRecord record, byte[] buffer, int offset, int length) {
        int count = record.read(buffer, offset, length);
        Speech current = speech;
        if (current != null && count > 0) {
            current.fill(record.getSampleRate(), record.getChannelCount(), buffer, offset, count);
        }
        return count;
    }

    /** Diagnostics: the audio the app really sends, after its echo canceller. */
    public static void onSend(byte[] buffer) {
        Speech current = speech;
        if (current != null) {
            int peak = Math.max(0, current.sentPeak);
            for (int i = 0; i + 1 < buffer.length; i += 2) {
                peak = Math.max(peak, Math.abs((buffer[i + 1] << 8) | (buffer[i] & 0xFF)));
            }
            current.sentPeak = peak;
        }
    }

    private static void report(Object fragment, Speech current) {
        try {
            Activity activity = (Activity) call(fragment, "getActivity");
            if (activity == null || activity.isFinishing()) {
                return;
            }
            int peak = 0;
            for (short sample : current.source.samples) {
                peak = Math.max(peak, Math.abs(sample));
            }
            String text = "1. Giọng đọc: " + 1000L * current.source.samples.length / current.source.sampleRate
                    + " ms, âm lượng " + peak * 100 / 32768 + "%"
                    + "\n2. Mở đàm thoại: " + (current.firstReadAt == 0 ? "KHÔNG MỞ"
                            : "sau " + (current.firstReadAt - current.createdAt) + " ms")
                    + "\n3. Micro: " + current.mic
                    + "\n4. Đã đưa vào: " + current.percentRead() + "%"
                    + "\n5. Âm lượng gửi đi: " + (current.sentPeak < 0 ? "không đo được" : current.sentPeak * 100 / 32768 + "%");
            new android.app.AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                    .setTitle("Chẩn đoán (bản thử 4)").setMessage(text).setPositiveButton("OK", null).show();
        } catch (Throwable t) {
            android.util.Log.e("MorpheTts", "Cannot report", t);
        }
    }

    /** Called from MonitorViewFragment.onResume. */
    public static void onMonitorResumed(Object fragment) {
        monitorFragment = new WeakReference<>(fragment);
    }

    /** Adds our item right after the app's own Talk item. The "edit functions" list is left alone, as it is saved. */
    public static void addFunctionItem(List<Object> items, boolean forEditing) {
        if (forEditing) {
            return;
        }
        try {
            for (int i = 0; i < items.size(); i++) {
                Object talk = items.get(i);
                if (!Integer.valueOf(FUNCTION_TALK).equals(call(talk, "getFunctionType"))) {
                    continue;
                }
                Context context = YooseeModSettings.appContext;
                int icon = drawable(context, "ic_morphe_tts");
                Class<?> type = talk.getClass();
                Object item = type.getConstructor().newInstance();
                type.getMethod("setDeviceId", String.class).invoke(item, call(talk, "getDeviceId"));
                type.getMethod("setFunctionType", Integer.class).invoke(item, FUNCTION_TTS);
                type.getMethod("setImageResId", Integer.class).invoke(item, icon != 0 ? icon : call(talk, "getImageResId"));
                type.getMethod("setEnable", boolean.class).invoke(item, call(talk, "getEnable"));
                type.getMethod("setText", String.class).invoke(item, tr(context, "Nhập chữ", "Type to talk"));
                items.add(i + 1, item);
                return;
            }
        } catch (Throwable t) {
            android.util.Log.e("MorpheTts", "Cannot add function item", t);
        }
    }

    /** Returns true when the tapped function bar item is ours. */
    public static boolean onFunctionClick(Object item) {
        try {
            if (!Integer.valueOf(FUNCTION_TTS).equals(call(item, "getFunctionType"))) {
                return false;
            }
            Object fragment = monitorFragment.get();
            Activity activity = fragment == null ? null : (Activity) call(fragment, "getActivity");
            if (activity != null) {
                showDialog(activity, (String) call(fragment, "getCurrentDeviceId"));
            }
            return true;
        } catch (Throwable t) {
            android.util.Log.e("MorpheTts", "Cannot open dialog", t);
            return false;
        }
    }

    private static void showDialog(final Activity activity, final String deviceId) {
        if (speech != null) {
            toast(activity, "Đang nói, chờ chút nhé.", "Still speaking, please wait.");
            return;
        }
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast(activity, "Hãy cho phép micro rồi bấm lại nút này.", "Allow the microphone, then tap this button again.");
            activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 0);
            return;
        }
        final SharedPreferences prefs = YooseeModSettings.getPrefs(activity);

        final EditText input = new EditText(activity);
        input.setHint(tr(activity, "Nhập nội dung cần nói", "Type what to say"));
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_TEXT)});
        input.setTextSize(16);
        input.setMinLines(2);
        input.setMaxLines(4);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        input.setBackground(YooseeModSettings.roundedRect(COLOR_FIELD, 0, 0, dp(activity, 8)));
        final Spinner voicePicker = new Spinner(activity);
        voicePicker.setContentDescription(tr(activity, "Giọng đọc", "Voice"));
        final SeekBar rate = slider(activity, prefs.getInt("tts_rate", 100));
        final SeekBar pitch = slider(activity, prefs.getInt("tts_pitch", 100));
        final TextView preview = button(activity, tr(activity, "Nghe thử", "Preview"), COLOR_TEXT, COLOR_FIELD);
        final TextView send = button(activity, tr(activity, "Gửi", "Send"), Color.WHITE, YooseeModSettings.COLOR_PRIMARY);

        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(activity, 20), 0, dp(activity, 20), dp(activity, 16));
        form.addView(input, new LinearLayout.LayoutParams(-1, -2));
        form.addView(row(activity, tr(activity, "Giọng đọc", "Voice"), voicePicker));
        form.addView(row(activity, tr(activity, "Tốc độ", "Speed"), rate));
        form.addView(row(activity, tr(activity, "Độ cao giọng", "Pitch"), pitch));
        LinearLayout buttons = new LinearLayout(activity);
        buttons.setPadding(0, dp(activity, 12), 0, 0);
        buttons.addView(preview, new LinearLayout.LayoutParams(0, dp(activity, 44), 1));
        LinearLayout.LayoutParams sendParams = new LinearLayout.LayoutParams(0, dp(activity, 44), 1);
        sendParams.setMarginStart(dp(activity, 12));
        buttons.addView(send, sendParams);
        form.addView(buttons);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);

        // Same look as the app's own bottom sheets: 64dp title bar, close icon on the left, bold 18sp title.
        FrameLayout header = new FrameLayout(activity);
        TextView title = new TextView(activity);
        title.setText(tr(activity, "Nhập chữ để nói", "Type to talk"));
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(COLOR_TEXT);
        header.addView(title, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        ImageView close = new ImageView(activity);
        close.setImageResource(drawable(activity, "icon_common_cancel_black"));
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setContentDescription(tr(activity, "Đóng", "Close"));
        header.addView(close, new FrameLayout.LayoutParams(dp(activity, 56), -1, Gravity.START));

        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setFitsSystemWindows(true);
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        float radius = dp(activity, 16);
        background.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        sheet.setBackground(background);
        sheet.addView(header, new LinearLayout.LayoutParams(-1, dp(activity, 64)));
        sheet.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        final List<Voice> voices = new ArrayList<>();
        final boolean[] sending = {false};
        final TextToSpeech[] engine = {null};

        final Dialog dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_Light_Dialog_NoActionBar);
        dialog.setContentView(sheet);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.setLayout(-1, -2);
        window.setWindowAnimations(android.R.style.Animation_InputMethod);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> {
            prefs.edit().putInt("tts_rate", percent(rate)).putInt("tts_pitch", percent(pitch)).apply();
            if (!sending[0]) {
                engine[0].shutdown();
            }
        });

        engine[0] = new TextToSpeech(activity.getApplicationContext(), status -> MAIN.post(() -> {
            if (!dialog.isShowing()) {
                return;
            }
            if (status != TextToSpeech.SUCCESS) {
                toast(activity, "Máy chưa có bộ đọc văn bản (TTS).", "No text-to-speech engine on this phone.");
                dialog.dismiss();
                return;
            }
            loadVoices(activity, engine[0], voices, voicePicker, prefs.getString("tts_voice", ""));
            setReady(preview, true);
            setReady(send, true);
        }));
        dialog.show();

        View.OnClickListener speak = v -> {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) {
                input.requestFocus();
                return;
            }
            TextToSpeech tts = engine[0];
            if (!voices.isEmpty()) {
                Voice voice = voices.get(voicePicker.getSelectedItemPosition());
                tts.setVoice(voice);
                prefs.edit().putString("tts_voice", voice.getName()).apply();
            }
            tts.setSpeechRate(percent(rate) / 100f);
            tts.setPitch(percent(pitch) / 100f);
            if (v == preview) {
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "preview");
                return;
            }
            sending[0] = true;
            synthesize(activity.getApplicationContext(), tts, text, deviceId);
            dialog.dismiss();
        };
        preview.setOnClickListener(speak);
        send.setOnClickListener(speak);
        setReady(preview, false);
        setReady(send, false);
    }

    private static void loadVoices(Context context, TextToSpeech tts, List<Voice> voices, Spinner picker, String saved) {
        Set<Voice> available = null;
        try {
            available = tts.getVoices();
        } catch (RuntimeException ignored) {
            // Some engines crash here; the engine's default voice still works.
        }
        if (available != null) {
            for (Voice voice : available) {
                Set<String> features = voice.getFeatures(); // null on some engines
                if (features == null || !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) {
                    voices.add(voice);
                }
            }
        }
        final String language = tr(context, "vi", Locale.getDefault().getLanguage());
        voices.sort((a, b) -> {
            boolean aFirst = a.getLocale().getLanguage().equals(language);
            boolean bFirst = b.getLocale().getLanguage().equals(language);
            return aFirst != bFirst ? (aFirst ? -1 : 1) : a.getName().compareTo(b.getName());
        });
        List<String> names = new ArrayList<>();
        Map<String, Integer> counts = new HashMap<>();
        int selected = 0;
        for (Voice voice : voices) {
            if (voice.getName().equals(saved)) {
                selected = names.size();
            }
            String locale = voice.getLocale().getDisplayName();
            int number = counts.merge(locale, 1, Integer::sum);
            names.add(locale + " " + number
                    + (voice.isNetworkConnectionRequired() ? tr(context, " (cần mạng)", " (online)") : ""));
        }
        if (names.isEmpty()) {
            names.add(tr(context, "Giọng mặc định của máy", "Phone's default voice"));
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(picker.getContext(), android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setAdapter(adapter);
        picker.setSelection(selected);
    }

    private static void synthesize(final Context context, final TextToSpeech tts, String text, final String deviceId) {
        final File file = new File(context.getCacheDir(), "morphe_tts_" + SystemClock.elapsedRealtimeNanos() + ".wav");
        tts.stop();
        final boolean[] finished = {false};
        final Consumer<TtsPcm> finish = pcm -> {
            if (finished[0]) {
                return;
            }
            finished[0] = true;
            file.delete();
            tts.shutdown();
            if (pcm == null) {
                toast(context, "Không tạo được giọng nói.", "Could not create the speech.");
            } else {
                startTalking(context, pcm, deviceId);
            }
        };
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {
            }

            @Override
            public void onDone(String id) {
                if (!UTTERANCE_SEND.equals(id)) {
                    return;
                }
                TtsPcm pcm = null;
                try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
                    byte[] wav = new byte[(int) in.length()];
                    in.readFully(wav);
                    pcm = TtsPcm.parseWav(wav);
                } catch (Exception e) {
                    android.util.Log.e("MorpheTts", "Cannot read speech", e);
                }
                final TtsPcm result = pcm;
                MAIN.post(() -> finish.accept(result));
            }

            @Override
            public void onError(String id) {
                if (UTTERANCE_SEND.equals(id)) {
                    MAIN.post(() -> finish.accept(null));
                }
            }
        });
        // Engines that lose their connection never report back.
        MAIN.postDelayed(() -> finish.accept(null), SYNTHESIS_TIMEOUT_MS);
        if (tts.synthesizeToFile(text, new Bundle(), file, UTTERANCE_SEND) != TextToSpeech.SUCCESS) {
            finish.accept(null);
        }
    }

    private static void startTalking(Context context, TtsPcm pcm, String deviceId) {
        Object fragment = monitorFragment.get();
        try {
            // The user may have left, or switched to another camera, while the speech was being created.
            if (fragment == null || !(Boolean) call(fragment, "isResumed") || (Boolean) call(fragment, "isHidden")
                    || !deviceId.equals(call(fragment, "getCurrentDeviceId"))) {
                toast(context, "Hãy mở màn hình xem camera rồi gửi lại.", "Open the camera view, then send again.");
                return;
            }
            if (speech != null || (Boolean) call(call(fragment, "getMFgViewModel"), "isTalking")) {
                toast(context, "Đang đàm thoại, hãy gửi lại sau.", "A talk is in progress, send again later.");
                return;
            }
            Speech current = new Speech(pcm);
            speech = current;
            call(fragment, "talkTouchDown");
            watch(context, fragment, current);
        } catch (Throwable t) {
            speech = null;
            android.util.Log.e("MorpheTts", "Cannot start talking", t);
            toast(context, "Không mở được đàm thoại.", "Could not start talking.");
        }
    }

    /** Ends the talk when the speech is over. The mic stays muted until the app stops reading it. */
    private static void watch(final Context context, final Object fragment, final Speech current) {
        MAIN.postDelayed(() -> {
            long now = SystemClock.elapsedRealtime();
            boolean started = current.lastReadAt != 0;
            boolean reading = started && now - current.lastReadAt < MIC_IDLE_MS;
            if (current.releasing && !reading) {
                if (started || now - current.createdAt > LATE_START_MS) {
                    speech = null;
                    report(fragment, current);
                } else {
                    watch(context, fragment, current);
                }
                return;
            }
            if (!current.releasing && current.finished && reading && now - current.finishedAt < TAIL_MS) {
                watch(context, fragment, current);
                return;
            }
            if (!current.releasing && !current.finished) {
                if (started ? reading : now - current.createdAt < START_TIMEOUT_MS) {
                    watch(context, fragment, current);
                    return;
                }
                toast(context, "Camera chưa nhận hết lời nói.", "The camera did not get the whole message.");
            }
            current.releasing = true;
            try {
                call(fragment, "talkTouchUp");
            } catch (Throwable t) {
                android.util.Log.e("MorpheTts", "Cannot stop talking", t);
            }
            watch(context, fragment, current);
        }, TICK_MS);
    }

    private static Object call(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }

    private static SeekBar slider(Context context, int percent) {
        SeekBar bar = new SeekBar(context);
        bar.setMax(150); // 50% to 200%
        bar.setProgress(percent - 50);
        bar.setProgressTintList(ColorStateList.valueOf(YooseeModSettings.COLOR_PRIMARY));
        bar.setThumbTintList(ColorStateList.valueOf(YooseeModSettings.COLOR_PRIMARY));
        return bar;
    }

    private static int percent(SeekBar bar) {
        return bar.getProgress() + 50;
    }

    private static LinearLayout row(Context context, String text, View control) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 48));
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextSize(15);
        label.setTextColor(COLOR_TEXT);
        row.addView(label, new LinearLayout.LayoutParams(dp(context, 100), -2));
        row.addView(control, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    private static TextView button(Context context, String text, int textColor, int fill) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(16);
        view.setTextColor(textColor);
        view.setGravity(Gravity.CENTER);
        view.setBackground(YooseeModSettings.roundedRect(fill, 0, 0, dp(context, 22)));
        return view;
    }

    private static void setReady(View view, boolean ready) {
        view.setEnabled(ready);
        view.setAlpha(ready ? 1f : 0.3f);
    }

    private static int drawable(Context context, String name) {
        return context.getResources().getIdentifier(name, "drawable", context.getPackageName());
    }

    private static void toast(Context context, String vi, String en) {
        Toast.makeText(context, tr(context, vi, en), Toast.LENGTH_LONG).show();
    }

    private static String tr(Context context, String vi, String en) {
        return YooseeModSettings.tr(context, vi, en);
    }

    private static int dp(Context context, int value) {
        return YooseeModSettings.dp(context, value);
    }
}
