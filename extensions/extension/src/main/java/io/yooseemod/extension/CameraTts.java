package io.yooseemod.extension;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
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
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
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
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Types text, speaks it with the phone's TTS engine and sends it through the camera's own talk channel. */
@SuppressWarnings("unused")
public final class CameraTts {
    private static final String BUTTON_TAG = "morphe_tts_button";
    private static final String UTTERANCE_SEND = "send";
    private static final int MAX_TEXT = 500;
    private static final long TICK_MS = 250;
    private static final long MIC_IDLE_MS = 800;
    private static final long START_TIMEOUT_MS = 15_000;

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
            finished = position >= pcm.length;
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
        try {
            monitorFragment = new WeakReference<>(fragment);
            final Activity activity = (Activity) call(fragment, "getActivity");
            ViewGroup content = activity.findViewById(android.R.id.content);
            if (content.findViewWithTag(BUTTON_TAG) != null) {
                return;
            }
            TextView button = new TextView(activity);
            button.setTag(BUTTON_TAG);
            button.setText("Aa🔊");
            button.setContentDescription(tr(activity, "Nhập chữ để nói qua camera", "Type to speak through the camera"));
            button.setTextColor(Color.WHITE);
            button.setGravity(Gravity.CENTER);
            button.setBackground(YooseeModSettings.roundedRect(0xB31677FF, 0, 0, dp(activity, 24)));
            button.setOnClickListener(v -> showDialog(activity));
            content.addView(button, new FrameLayout.LayoutParams(
                    dp(activity, 56), dp(activity, 48), Gravity.END | Gravity.CENTER_VERTICAL));
        } catch (Throwable t) {
            android.util.Log.e("MorpheTts", "Cannot add button", t);
        }
    }

    private static void showDialog(final Activity activity) {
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
        input.setMaxLines(4);
        final Spinner voicePicker = new Spinner(activity);
        voicePicker.setContentDescription(tr(activity, "Giọng đọc", "Voice"));
        final SeekBar rate = slider(activity, prefs.getInt("tts_rate", 100));
        final SeekBar pitch = slider(activity, prefs.getInt("tts_pitch", 100));

        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 20);
        form.setPadding(pad, pad / 2, pad, 0);
        form.addView(input);
        form.addView(label(activity, "Giọng đọc", "Voice"));
        form.addView(voicePicker);
        form.addView(label(activity, "Tốc độ", "Speed"));
        form.addView(rate);
        form.addView(label(activity, "Độ cao giọng", "Pitch"));
        form.addView(pitch);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);

        final List<Voice> voices = new ArrayList<>();
        final boolean[] sending = {false};
        final TextToSpeech[] engine = {null};

        final AlertDialog dialog = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle(tr(activity, "Nói qua camera", "Speak through the camera"))
                .setView(scroll)
                .setPositiveButton(tr(activity, "Gửi", "Send"), null)
                .setNeutralButton(tr(activity, "Nghe thử", "Preview"), null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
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
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(true);
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setEnabled(true);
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
            if (v == dialog.getButton(DialogInterface.BUTTON_NEUTRAL)) {
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "preview");
                return;
            }
            sending[0] = true;
            synthesize(activity.getApplicationContext(), tts, text);
            dialog.dismiss();
        };
        for (int which : new int[]{DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEUTRAL}) {
            dialog.getButton(which).setEnabled(false);
            dialog.getButton(which).setOnClickListener(speak);
        }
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
                if (!voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) {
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
        int selected = 0;
        for (Voice voice : voices) {
            if (voice.getName().equals(saved)) {
                selected = names.size();
            }
            names.add(voice.getLocale().getDisplayName() + " · " + voice.getName()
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

    private static void synthesize(final Context context, final TextToSpeech tts, String text) {
        final File file = new File(context.getCacheDir(), "morphe_tts.wav");
        tts.stop();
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
                finish(pcm);
            }

            @Override
            public void onError(String id) {
                if (UTTERANCE_SEND.equals(id)) {
                    finish(null);
                }
            }

            private void finish(final TtsPcm pcm) {
                file.delete();
                MAIN.post(() -> {
                    tts.shutdown();
                    if (pcm == null) {
                        toast(context, "Không tạo được giọng nói.", "Could not create the speech.");
                    } else {
                        startTalking(context, pcm);
                    }
                });
            }
        });
        if (tts.synthesizeToFile(text, new Bundle(), file, UTTERANCE_SEND) != TextToSpeech.SUCCESS) {
            tts.shutdown();
            toast(context, "Không tạo được giọng nói.", "Could not create the speech.");
        }
    }

    private static void startTalking(Context context, TtsPcm pcm) {
        Object fragment = monitorFragment.get();
        try {
            if (speech != null || fragment == null
                    || !(Boolean) call(fragment, "isResumed") || (Boolean) call(fragment, "isHidden")) {
                toast(context, "Hãy mở màn hình xem camera rồi gửi lại.", "Open the camera view, then send again.");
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
                speech = null;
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
        return bar;
    }

    private static int percent(SeekBar bar) {
        return bar.getProgress() + 50;
    }

    private static TextView label(Context context, String vi, String en) {
        TextView view = new TextView(context);
        view.setText(tr(context, vi, en));
        view.setPadding(0, dp(context, 12), 0, 0);
        return view;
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
