package io.yooseemod.extension;

import static io.yooseemod.extension.YooseeModSettings.dp;
import static io.yooseemod.extension.YooseeModSettings.tr;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Language, gender and voice rows. The language starts as the app's own language.
 * Voices whose name does not tell their gender speak a short sample into a file, once, to measure their pitch.
 */
final class VoicePicker {
    private static final String[] LANGUAGES = {"vi", "en"};
    private static final String UTTERANCE_MEASURE = "measure";
    /** Starts the names of the voices that {@link VieNeu} speaks, the others belong to the phone's engine. */
    private static final String VIENEU = "VieNeu-";

    private final Context context;
    private final SharedPreferences prefs;
    private final TextView[] languageButtons = new TextView[LANGUAGES.length];
    private final TextView[] genderButtons = new TextView[VoiceGender.values().length];
    private final Spinner spinner;
    private final TextView download;
    private final List<Voice> available = new ArrayList<>();
    /** The voices in the spinner, in the same order. */
    private final List<Voice> shown = new ArrayList<>();
    /** Measured pitch in Hz by voice id, 0 when it could not be measured. */
    private final Map<String, Integer> pitches = new HashMap<>();
    private final File sample;
    private String language;
    /** The voice selected without the user, so a later and better choice may replace it. */
    private String automatic;
    private TextToSpeech tts;
    private boolean measuring;
    private volatile String measuredId;

    VoicePicker(Context context, SharedPreferences prefs, LinearLayout form) {
        this.context = context;
        this.prefs = prefs;
        sample = new File(context.getCacheDir(), "morphe_tts_sample.wav");
        language = tr(context, "vi", "en");
        languageButtons[0] = CameraTts.button(context, "Tiếng Việt", 0, 0);
        languageButtons[1] = CameraTts.button(context, "English", 0, 0);
        for (int i = 0; i < LANGUAGES.length; i++) {
            final String choice = LANGUAGES[i];
            languageButtons[i].setOnClickListener(v -> selectLanguage(choice));
        }
        for (VoiceGender gender : VoiceGender.values()) {
            TextView button = CameraTts.button(context, name(gender), 0, 0);
            button.setOnClickListener(v -> selectGender(gender, prefs.getString("tts_voice_" + language, "")));
            genderButtons[gender.ordinal()] = button;
        }
        spinner = new Spinner(context);
        spinner.setContentDescription(tr(context, "Giọng đọc", "Voice"));
        form.addView(CameraTts.row(context, tr(context, "Ngôn ngữ", "Language"), segments(languageButtons)));
        form.addView(CameraTts.row(context, tr(context, "Giới tính", "Gender"), segments(genderButtons)));
        form.addView(CameraTts.row(context, tr(context, "Giọng đọc", "Voice"), spinner));
        download = CameraTts.button(context, "", YooseeModSettings.COLOR_PRIMARY, CameraTts.COLOR_FIELD);
        download.setTextSize(14);
        download.setOnClickListener(v -> {
            VieNeu.download(context);
            showDownload();
        });
        form.addView(download, new LinearLayout.LayoutParams(-1, dp(context, 36)));
        addVieNeu();
        selectLanguage(language);
    }

    void load(TextToSpeech engine) {
        tts = engine;
        Set<Voice> voices = null;
        try {
            voices = tts.getVoices();
        } catch (RuntimeException ignored) {
            // Some engines crash here; the engine's default voice still works.
        }
        if (voices != null) {
            for (Voice voice : voices) {
                Set<String> features = voice.getFeatures(); // null on some engines
                if (features == null || !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) {
                    available.add(voice);
                }
            }
        }
        // VieNeu and offline voices first, then American English before the other accents.
        available.sort((a, b) -> {
            int order = Boolean.compare(!a.getName().startsWith(VIENEU), !b.getName().startsWith(VIENEU));
            if (order == 0) {
                order = Boolean.compare(a.isNetworkConnectionRequired(), b.isNetworkConnectionRequired());
            }
            if (order == 0) {
                order = Boolean.compare(!a.getLocale().getCountry().startsWith("US"), !b.getLocale().getCountry().startsWith("US"));
            }
            // The VieNeu voices keep the order of their pack.
            return order != 0 || a.getName().startsWith(VIENEU) ? order : a.getName().compareTo(b.getName());
        });
        for (Voice voice : available) {
            int hz = prefs.getInt("tts_hz_" + id(voice), 0);
            if (hz > 0) {
                pitches.put(id(voice), hz);
            }
        }
        for (String each : LANGUAGES) {
            List<Voice> spoken = voices(each);
            if (spoken.size() == 1) {
                // An engine with one voice may speak as someone else since last time, if the user changed its speaker.
                pitches.remove(id(spoken.get(0)));
            }
        }
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {
            }

            @Override
            public void onDone(String id) {
                if (!UTTERANCE_MEASURE.equals(id)) {
                    return;
                }
                int hz = 0;
                try {
                    hz = TtsPcm.parseWav(CameraTts.readFile(sample)).pitch();
                } catch (Exception e) {
                    android.util.Log.e("MorpheTts", "Cannot measure voice", e);
                }
                measured(hz);
            }

            @Override
            public void onError(String id) {
                if (UTTERANCE_MEASURE.equals(id)) {
                    measured(0);
                }
            }

            @Override
            public void onStop(String id, boolean interrupted) {
                // The preview took over, so try the same voice again after it.
                if (UTTERANCE_MEASURE.equals(id)) {
                    measured(-1);
                }
            }
        });
        selectLanguage(language);
        VieNeu.onProgress = () -> {
            if (VieNeu.progress < 0) {
                addVieNeu();
                selectLanguage(language);
            }
            showDownload();
        };
    }

    private void addVieNeu() {
        int place = 0;
        for (String line : VieNeu.voices(context)) {
            available.add(place++, new Voice(VIENEU + line.replace('\t', '-'), new Locale("vi", "VN"),
                    Voice.QUALITY_VERY_HIGH, Voice.LATENCY_HIGH, false, null));
        }
    }

    private void showDownload() {
        boolean wanted = language.equals("vi") && VieNeu.isSupported() && VieNeu.voices(context).isEmpty();
        download.setVisibility(wanted ? View.VISIBLE : View.GONE);
        CameraTts.setReady(download, VieNeu.progress < 0);
        download.setText(VieNeu.progress < 0
                ? tr(context, "Tải giọng hay hơn (", "Download better voices (") + VieNeu.SIZE_MB + " MB)"
                : tr(context, "Đang tải giọng… ", "Downloading voices… ") + VieNeu.progress + "%");
    }

    /** Must be called before the engine is used for anything but a preview. */
    void stop() {
        tts = null;
        VieNeu.onProgress = null;
        sample.delete();
    }

    private void measured(int hz) {
        String id = measuredId;
        CameraTts.MAIN.post(() -> {
            measuring = false;
            if (hz >= 0) {
                pitches.put(id, hz);
            }
            if (hz > 0) {
                prefs.edit().putInt("tts_hz_" + id, hz).apply();
            }
            measureNext();
            if (!measuring) {
                selectLanguage(language);
            }
        });
    }

    private void measureNext() {
        if (tts == null || measuring) {
            return;
        }
        for (Voice voice : voices(language)) {
            String id = id(voice);
            if (VoiceGender.of(voice.getName()) != VoiceGender.UNKNOWN || pitches.containsKey(id)) {
                continue;
            }
            // The sliders' values must not change what is measured.
            tts.setSpeechRate(1);
            tts.setPitch(1);
            String text = language.equals("vi") ? "Xin chào, tôi đang nói chuyện với bạn." : "Hello, I am talking to you now.";
            measuredId = id;
            measuring = tts.setVoice(voice) == TextToSpeech.SUCCESS
                    && tts.synthesizeToFile(text, new Bundle(), sample, UTTERANCE_MEASURE) == TextToSpeech.SUCCESS;
            if (measuring) {
                break;
            }
            pitches.put(id, 0);
        }
    }

    /** Sets the chosen voice, or returns false when the phone has none for the chosen language. */
    boolean apply(TextToSpeech tts) {
        if (shown.isEmpty()) {
            return tts.setLanguage(new Locale(language)) >= TextToSpeech.LANG_AVAILABLE;
        }
        Voice voice = shown.get(spinner.getSelectedItemPosition());
        prefs.edit().putString("tts_voice_" + language, voice.getName()).apply();
        return vieNeuVoice() >= 0 || tts.setVoice(voice) == TextToSpeech.SUCCESS;
    }

    /** The number of the selected voice in the VieNeu pack, or -1 for a voice of the phone's engine. */
    int vieNeuVoice() {
        String name = shown.isEmpty() ? "" : shown.get(spinner.getSelectedItemPosition()).getName();
        List<String> names = VieNeu.voices(context);
        for (int i = 0; i < names.size(); i++) {
            if (name.equals(VIENEU + names.get(i).replace('\t', '-'))) {
                return i;
            }
        }
        return -1;
    }

    private void selectLanguage(String choice) {
        Voice current = shown.isEmpty() ? null : shown.get(spinner.getSelectedItemPosition());
        String wanted = prefs.getString("tts_voice_" + choice, "");
        if (current != null && choice.equals(language) && !current.getName().equals(automatic)) {
            wanted = current.getName(); // picked by the user
        }
        language = choice;
        measureNext();
        showDownload();
        for (int i = 0; i < LANGUAGES.length; i++) {
            highlight(languageButtons[i], LANGUAGES[i].equals(choice));
        }
        VoiceGender first = null;
        for (VoiceGender gender : VoiceGender.values()) {
            List<Voice> voices = voices(gender);
            TextView button = genderButtons[gender.ordinal()];
            CameraTts.setReady(button, !voices.isEmpty());
            button.setText(name(gender));
            button.setVisibility(gender == VoiceGender.UNKNOWN && voices.isEmpty() ? View.GONE : View.VISIBLE);
            for (Voice voice : voices) {
                if (first == null || voice.getName().equals(wanted)) {
                    first = gender;
                }
            }
        }
        selectGender(first, wanted);
        automatic = shown.isEmpty() || shown.get(spinner.getSelectedItemPosition()).getName().equals(wanted)
                ? null : shown.get(spinner.getSelectedItemPosition()).getName();
    }

    private void selectGender(VoiceGender choice, String wanted) {
        for (VoiceGender gender : VoiceGender.values()) {
            highlight(genderButtons[gender.ordinal()], gender == choice);
        }
        shown.clear();
        if (choice != null) {
            shown.addAll(voices(choice));
        }
        List<String> names = new ArrayList<>();
        Map<String, Integer> numbers = new HashMap<>();
        int selected = 0;
        for (Voice voice : shown) {
            if (voice.getName().equals(wanted)) {
                selected = names.size();
            }
            if (voice.getName().startsWith(VIENEU)) {
                names.add(voice.getName().split("-")[1]);
                continue;
            }
            String id = id(voice);
            Integer number = numbers.get(id);
            if (number == null) {
                number = numbers.size() + 1;
                numbers.put(id, number);
            }
            String country = voice.getLocale().getDisplayCountry(new Locale(tr(context, "vi", "en")));
            names.add((choice == VoiceGender.UNKNOWN ? tr(context, "Giọng", "Voice") : name(choice)) + " " + number
                    + (language.equals("en") && !country.isEmpty() ? " - " + country : "")
                    + (voice.isNetworkConnectionRequired() ? tr(context, " (cần mạng)", " (online)") : ""));
        }
        if (names.isEmpty()) {
            names.add(tr(context, "Giọng mặc định của máy", "Phone's default voice"));
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selected);
    }

    private List<Voice> voices(String wantedLanguage) {
        List<Voice> result = new ArrayList<>();
        for (Voice voice : available) {
            // Some engines use three-letter codes (vie, eng).
            if (voice.getLocale().getLanguage().startsWith(wantedLanguage)) {
                result.add(voice);
            }
        }
        return result;
    }

    private List<Voice> voices(VoiceGender wantedGender) {
        List<Voice> result = new ArrayList<>();
        List<Integer> measured = new ArrayList<>();
        for (Voice voice : voices(language)) {
            measured.add(pitches.getOrDefault(id(voice), 0));
        }
        int limit = VoiceGender.limit(measured);
        for (Voice voice : voices(language)) {
            VoiceGender gender = VoiceGender.of(voice.getName());
            int hz = pitches.getOrDefault(id(voice), 0);
            if (gender == VoiceGender.UNKNOWN && hz > 0) {
                gender = hz < limit ? VoiceGender.MALE : VoiceGender.FEMALE;
            }
            if (gender == wantedGender) {
                result.add(voice);
            }
        }
        return result;
    }

    /** The offline and online versions of one voice have the same id. */
    private static String id(Voice voice) {
        return voice.getName().replaceAll("-(local|network)$", "");
    }

    private String name(VoiceGender gender) {
        switch (gender) {
            case FEMALE:
                return tr(context, "Nữ", "Female");
            case MALE:
                return tr(context, "Nam", "Male");
            default:
                return measuring ? tr(context, "Đang đo…", "Checking…") : tr(context, "Khác", "Other");
        }
    }

    private LinearLayout segments(TextView[] buttons) {
        LinearLayout row = new LinearLayout(context);
        for (TextView button : buttons) {
            button.setTextSize(14);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(context, 36), 1);
            params.setMarginEnd(dp(context, 8));
            row.addView(button, params);
        }
        return row;
    }

    private void highlight(TextView button, boolean selected) {
        button.setSelected(selected);
        button.setTextColor(selected ? Color.WHITE : CameraTts.COLOR_TEXT);
        button.setBackground(YooseeModSettings.roundedRect(
                selected ? YooseeModSettings.COLOR_PRIMARY : CameraTts.COLOR_FIELD, 0, 0, dp(context, 18)));
    }
}
