package io.yooseemod.extension;

import static io.yooseemod.extension.YooseeModSettings.dp;
import static io.yooseemod.extension.YooseeModSettings.tr;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Language, gender and voice rows. The language starts as the app's own language. */
final class VoicePicker {
    private static final String[] LANGUAGES = {"vi", "en"};

    private final Context context;
    private final SharedPreferences prefs;
    private final TextView[] languageButtons = new TextView[LANGUAGES.length];
    private final TextView[] genderButtons = new TextView[VoiceGender.values().length];
    private final Spinner spinner;
    private final List<Voice> available = new ArrayList<>();
    /** The voices in the spinner, in the same order. */
    private final List<Voice> shown = new ArrayList<>();
    private String language;

    VoicePicker(Context context, SharedPreferences prefs, LinearLayout form) {
        this.context = context;
        this.prefs = prefs;
        language = tr(context, "vi", "en");
        languageButtons[0] = CameraTts.button(context, "Tiếng Việt", 0, 0);
        languageButtons[1] = CameraTts.button(context, "English", 0, 0);
        for (int i = 0; i < LANGUAGES.length; i++) {
            final String choice = LANGUAGES[i];
            languageButtons[i].setOnClickListener(v -> selectLanguage(choice));
        }
        for (VoiceGender gender : VoiceGender.values()) {
            TextView button = CameraTts.button(context, name(gender), 0, 0);
            button.setOnClickListener(v -> selectGender(gender));
            genderButtons[gender.ordinal()] = button;
        }
        spinner = new Spinner(context);
        spinner.setContentDescription(tr(context, "Giọng đọc", "Voice"));
        form.addView(CameraTts.row(context, tr(context, "Ngôn ngữ", "Language"), segments(languageButtons)));
        form.addView(CameraTts.row(context, tr(context, "Giới tính", "Gender"), segments(genderButtons)));
        form.addView(CameraTts.row(context, tr(context, "Giọng đọc", "Voice"), spinner));
        selectLanguage(language);
    }

    void load(TextToSpeech tts) {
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
        // Offline voices first, then American English before the other accents.
        available.sort((a, b) -> {
            int order = Boolean.compare(a.isNetworkConnectionRequired(), b.isNetworkConnectionRequired());
            if (order == 0) {
                order = Boolean.compare(!a.getLocale().getCountry().startsWith("US"), !b.getLocale().getCountry().startsWith("US"));
            }
            return order != 0 ? order : a.getName().compareTo(b.getName());
        });
        selectLanguage(language);
    }

    /** Sets the chosen voice, or returns false when the phone has none for the chosen language. */
    boolean apply(TextToSpeech tts) {
        if (shown.isEmpty()) {
            return tts.setLanguage(new Locale(language)) >= TextToSpeech.LANG_AVAILABLE;
        }
        Voice voice = shown.get(spinner.getSelectedItemPosition());
        prefs.edit().putString("tts_voice_" + language, voice.getName()).apply();
        return tts.setVoice(voice) == TextToSpeech.SUCCESS;
    }

    private void selectLanguage(String choice) {
        language = choice;
        for (int i = 0; i < LANGUAGES.length; i++) {
            highlight(languageButtons[i], LANGUAGES[i].equals(choice));
        }
        VoiceGender first = null;
        String saved = prefs.getString("tts_voice_" + language, "");
        for (VoiceGender gender : VoiceGender.values()) {
            List<Voice> voices = voices(gender);
            TextView button = genderButtons[gender.ordinal()];
            CameraTts.setReady(button, !voices.isEmpty());
            button.setVisibility(gender == VoiceGender.UNKNOWN && voices.isEmpty() ? View.GONE : View.VISIBLE);
            for (Voice voice : voices) {
                if (first == null || voice.getName().equals(saved)) {
                    first = gender;
                }
            }
        }
        selectGender(first);
    }

    private void selectGender(VoiceGender choice) {
        for (VoiceGender gender : VoiceGender.values()) {
            highlight(genderButtons[gender.ordinal()], gender == choice);
        }
        shown.clear();
        if (choice != null) {
            shown.addAll(voices(choice));
        }
        String saved = prefs.getString("tts_voice_" + language, "");
        List<String> names = new ArrayList<>();
        Map<String, Integer> numbers = new HashMap<>();
        int selected = 0;
        for (Voice voice : shown) {
            if (voice.getName().equals(saved)) {
                selected = names.size();
            }
            // The offline and online versions of one voice share a number.
            String id = voice.getName().replaceAll("-(local|network)$", "");
            Integer number = numbers.get(id);
            if (number == null) {
                number = numbers.size() + 1;
                numbers.put(id, number);
            }
            String country = voice.getLocale().getDisplayCountry(new Locale(tr(context, "vi", "en")));
            names.add(name(choice) + " " + number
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

    private List<Voice> voices(VoiceGender gender) {
        List<Voice> result = new ArrayList<>();
        for (Voice voice : available) {
            // Some engines use three-letter codes (vie, eng).
            if (voice.getLocale().getLanguage().startsWith(language) && VoiceGender.of(voice.getName()) == gender) {
                result.add(voice);
            }
        }
        return result;
    }

    private String name(VoiceGender gender) {
        switch (gender) {
            case FEMALE:
                return tr(context, "Nữ", "Female");
            case MALE:
                return tr(context, "Nam", "Male");
            default:
                return tr(context, "Khác", "Other");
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
