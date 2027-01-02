package io.yooseemod.extension;

/** Run main() to check the voice names. */
final class VoiceGenderCheck {
    public static void main(String[] args) {
        check(VoiceGender.FEMALE, "vi-vn-x-vic-local", "vi-vn-x-vid-network", "vi-vn-x-vif-local", "vi-VN-language",
                "en-us-x-sfg-local", "en-gb-x-gbg-network", "vi-VN-SMTf00", "en-us-x-sfg#female_1-local");
        check(VoiceGender.MALE, "vi-vn-x-vie-local", "vi-vn-x-gft-network", "en-us-x-iom-local", "en-gb-x-rjs-local",
                "vi-VN-SMTm00", "en-us-x-sfg#male_1-local");
        check(VoiceGender.UNKNOWN, "vi", "en-us-x-zzz-local", "vi-VN-default");
        System.out.println("OK");
    }

    private static void check(VoiceGender expected, String... names) {
        for (String name : names) {
            if (VoiceGender.of(name) != expected) {
                throw new AssertionError(name + " is " + VoiceGender.of(name) + ", expected " + expected);
            }
        }
    }
}
