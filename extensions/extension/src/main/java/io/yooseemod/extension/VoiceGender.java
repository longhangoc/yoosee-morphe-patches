package io.yooseemod.extension;

import java.util.Collection;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Android does not report a voice's gender, so it comes from the voice's name, or else from its pitch. */
enum VoiceGender {
    FEMALE, MALE, UNKNOWN;

    // Google's English voices as listed by https://github.com/readium/speech. Published lists contradict each other
    // about the Vietnamese ones, so those are left to the pitch. Samsung does not document
    // its names (vi-VN-SMTf00), the letter is read as female or male.
    private static final Pattern FEMALE_NAME = Pattern.compile("en-(au|gb|in|us)-language"
            + "|en-au-x-au[ac]-.*|en-gb-x-gb[acg]-.*|en-in-x-en[ac]-.*"
            + "|en-us-x-(iob|iog|sfg|tpc|tpf)-.*|.*-smtf\\d+|.*female.*");
    private static final Pattern MALE_NAME = Pattern.compile("en-au-x-au[bd]-.*|en-gb-x-(gbb|gbd|rjs)-.*|en-in-x-en[de]-.*"
            + "|en-us-x-(iol|iom|tpd)-.*|.*-smtm\\d+|.*male.*");

    static VoiceGender of(String voiceName) {
        String name = voiceName.toLowerCase(Locale.ROOT);
        return FEMALE_NAME.matcher(name).matches() ? FEMALE
                : MALE_NAME.matcher(name).matches() ? MALE : UNKNOWN;
    }

    /**
     * The pitch in Hz that separates male from female voices: the widest gap between the phone's voices, or 175.
     * The 36 labelled Vietnamese voices of VieNeu-TTS measure 90 to 165 for men and 182 to 242 for women.
     * shortcut: a lone low female voice counts as male, let the user correct it if that matters.
     */
    static int limit(Collection<Integer> pitches) {
        int limit = 175;
        int widest = 25;
        int previous = 0;
        for (int hz : new TreeSet<>(pitches)) {
            int middle = (previous + hz) / 2;
            if (previous > 0 && hz - previous > widest && middle >= 140 && middle <= 210) {
                widest = hz - previous;
                limit = middle;
            }
            previous = hz;
        }
        return limit;
    }
}
