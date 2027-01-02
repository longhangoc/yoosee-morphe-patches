package io.yooseemod.extension;

/** Run main() to check the voice names. */
final class VoiceGenderCheck {
    public static void main(String[] args) {
        check(VoiceGender.FEMALE, "en-us-x-sfg-local", "en-gb-x-gbg-network", "vi-VN-SMTf00", "en-us-x-sfg#female_1-local");
        check(VoiceGender.MALE, "en-us-x-iom-local", "en-gb-x-rjs-local",
                "vi-VN-SMTm00", "en-us-x-sfg#male_1-local");
        check(VoiceGender.UNKNOWN, "vi", "en-us-x-zzz-local", "vi-VN-default", "vi-vn-x-vic-local");
        limit(175);
        limit(175, 0, 0, 225);
        limit(175, 213, 250, 313);
        limit(175, 105, 126, 146, 166, 181);
        limit(197, 181, 213, 105, 126, 146, 166, 250); // real Vietnamese speakers
        limit(175, 90, 104, 114, 132, 148, 165, 182, 195, 208, 242); // labelled voices of VieNeu-TTS
        limit(144, 163, 126, 175, 197, 83, 104, 116); // low voices of another engine
        System.out.println("OK");
    }

    private static void limit(int expected, Integer... pitches) {
        int limit = VoiceGender.limit(java.util.Arrays.asList(pitches));
        if (limit != expected) {
            throw new AssertionError(java.util.Arrays.toString(pitches) + " split at " + limit + ", expected " + expected);
        }
    }

    private static void check(VoiceGender expected, String... names) {
        for (String name : names) {
            if (VoiceGender.of(name) != expected) {
                throw new AssertionError(name + " is " + VoiceGender.of(name) + ", expected " + expected);
            }
        }
    }
}
