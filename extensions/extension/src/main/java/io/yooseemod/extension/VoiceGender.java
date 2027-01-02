package io.yooseemod.extension;

import java.util.Locale;
import java.util.regex.Pattern;

/** Android does not report a voice's gender, so it is looked up by the voice's name. */
enum VoiceGender {
    FEMALE, MALE, UNKNOWN;

    // Google voices as listed by https://github.com/readium/speech. Samsung does not document
    // its names (vi-VN-SMTf00), the letter is read as female or male.
    private static final Pattern FEMALE_NAME = Pattern.compile("(vi-vn|en-(au|gb|in|us))-language"
            + "|vi-vn-x-vi[cdf]-.*|en-au-x-au[ac]-.*|en-gb-x-gb[acg]-.*|en-in-x-en[ac]-.*"
            + "|en-us-x-(iob|iog|sfg|tpc|tpf)-.*|.*-smtf\\d+|.*female.*");
    private static final Pattern MALE_NAME = Pattern.compile("vi-vn-x-(vie|gft)-.*"
            + "|en-au-x-au[bd]-.*|en-gb-x-(gbb|gbd|rjs)-.*|en-in-x-en[de]-.*"
            + "|en-us-x-(iol|iom|tpd)-.*|.*-smtm\\d+|.*male.*");

    static VoiceGender of(String voiceName) {
        String name = voiceName.toLowerCase(Locale.ROOT);
        return FEMALE_NAME.matcher(name).matches() ? FEMALE
                : MALE_NAME.matcher(name).matches() ? MALE : UNKNOWN;
    }
}
