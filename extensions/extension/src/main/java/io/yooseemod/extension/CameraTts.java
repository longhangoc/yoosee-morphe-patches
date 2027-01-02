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
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.InputFilter;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/** Types text, speaks it with the phone's TTS engine and sends it through the camera's own talk channel. */
@SuppressWarnings("unused")
public final class CameraTts {
    private static final int FUNCTION_TALK = 11;
    private static final int FUNCTION_TTS = 1000;
    private static final String UTTERANCE_SEND = "send";
    static final int COLOR_TEXT = 0xE6000000;
    static final int COLOR_FIELD = 0xFFF5F5F5;
    private static final int MAX_TEXT = 500;
    private static final long TICK_MS = 250;
    private static final long MIC_IDLE_MS = 800;
    private static final long START_TIMEOUT_MS = 15_000;
    /** A talk that opens late is still muted and closed until this long after sending. */
    private static final long LATE_START_MS = 45_000;
    private static final long SYNTHESIS_TIMEOUT_MS = 30_000;
    /** Ending the talk tells the camera to stop at once, so give it time to play what it has buffered. */
    private static final long TAIL_MS = 3_000;

    static final Handler MAIN = new Handler(Looper.getMainLooper());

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
        private byte[] pcm;
        private int position;

        Speech(TtsPcm source) {
            this.source = source;
        }

        synchronized void fill(int sampleRate, int channels, byte[] buffer, int offset, int length) {
            lastReadAt = SystemClock.elapsedRealtime();
            if (pcm == null) {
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

        // The sheet is always white, so its controls must not take their colors from a dark activity theme.
        final Context light = new ContextThemeWrapper(activity, android.R.style.Theme_DeviceDefault_Light_Dialog_NoActionBar);
        final EditText input = new EditText(light);
        input.setHint(tr(activity, "Nhập nội dung cần nói", "Type what to say"));
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_TEXT)});
        input.setTextSize(16);
        input.setMinLines(2);
        input.setMaxLines(4);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        input.setBackground(YooseeModSettings.roundedRect(COLOR_FIELD, 0, 0, dp(activity, 8)));
        final SeekBar rate = slider(light, prefs.getInt("tts_rate", 100));
        final SeekBar pitch = slider(light, prefs.getInt("tts_pitch", 100));
        final TextView preview = button(activity, tr(activity, "Nghe thử", "Preview"), COLOR_TEXT, COLOR_FIELD);
        final TextView send = button(activity, tr(activity, "Gửi", "Send"), Color.WHITE, YooseeModSettings.COLOR_PRIMARY);

        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(activity, 20), 0, dp(activity, 20), dp(activity, 16));
        form.addView(input, new LinearLayout.LayoutParams(-1, -2));
        final VoicePicker voicePicker = new VoicePicker(light, prefs, form);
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

        final boolean[] sending = {false};
        final TextToSpeech[] engine = {null};
        final AudioTrack[] playing = {null};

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
            voicePicker.stop();
            VieNeu.release();
            if (playing[0] != null) {
                playing[0].release();
            }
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
            voicePicker.load(engine[0]);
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
            if (!voicePicker.apply(tts)) {
                toast(activity, "Giọng này chưa dùng được. Hãy tải giọng trong cài đặt Chuyển văn bản thành giọng nói của máy.",
                        "This voice is not available. Download it in the phone's text-to-speech settings.");
                return;
            }
            tts.stop();
            if (playing[0] != null) {
                playing[0].release();
                playing[0] = null;
            }
            int voice = voicePicker.vieNeuVoice();
            if (voice >= 0) {
                setReady(preview, false);
                setReady(send, false);
                toast(activity, "Đang tạo giọng nói…", "Creating the speech…");
                Context context = activity.getApplicationContext();
                float speed = percent(rate) / 100f;
                float height = percent(pitch) / 100f;
                VieNeu.WORKER.execute(() -> {
                    TtsPcm pcm = null;
                    String error = "";
                    try {
                        pcm = VieNeu.speak(context, voice, text, speed, height);
                    } catch (Throwable t) { // also when the native library does not load
                        android.util.Log.e("MorpheTts", "Cannot create speech", t);
                        error = "\n" + t;
                    }
                    TtsPcm result = pcm;
                    String reason = error;
                    MAIN.post(() -> {
                        if (result == null) {
                            toast(context, "Không tạo được giọng nói." + reason, "Could not create the speech." + reason);
                        } else if (v == send) {
                            startTalking(context, result, deviceId);
                        } else if (dialog.isShowing()) {
                            playing[0] = play(result);
                            if (playing[0] == null) {
                                toast(context, "Không phát được trên điện thoại.", "Could not play it on the phone.");
                            }
                        }
                        setReady(preview, true);
                        setReady(send, true);
                    });
                });
                if (v == send) {
                    dialog.dismiss();
                }
                return;
            }
            tts.setSpeechRate(percent(rate) / 100f);
            tts.setPitch(percent(pitch) / 100f);
            if (v == preview) {
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "preview");
                return;
            }
            voicePicker.stop();
            sending[0] = true;
            synthesize(activity.getApplicationContext(), tts, text, deviceId);
            dialog.dismiss();
        };
        preview.setOnClickListener(speak);
        send.setOnClickListener(speak);
        setReady(preview, false);
        setReady(send, false);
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
                try {
                    pcm = TtsPcm.parseWav(readFile(file));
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

    /** Returns null when the phone cannot play it. */
    private static AudioTrack play(TtsPcm pcm) {
        byte[] sound = pcm.convert(pcm.sampleRate, 1);
        AudioTrack track = new AudioTrack(AudioManager.STREAM_MUSIC, pcm.sampleRate, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT, sound.length, AudioTrack.MODE_STATIC);
        if (track.write(sound, 0, sound.length) != sound.length) {
            track.release();
            return null;
        }
        track.play();
        return track;
    }

    static byte[] readFile(File file) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            byte[] bytes = new byte[(int) in.length()];
            in.readFully(bytes);
            return bytes;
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

    static LinearLayout row(Context context, String text, View control) {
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

    static TextView button(Context context, String text, int textColor, int fill) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(16);
        view.setTextColor(textColor);
        view.setGravity(Gravity.CENTER);
        view.setBackground(YooseeModSettings.roundedRect(fill, 0, 0, dp(context, 22)));
        return view;
    }

    static void setReady(View view, boolean ready) {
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
