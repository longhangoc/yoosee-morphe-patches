package io.yooseemod.extension;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Writes numbers, times, dates and units out as Vietnamese words, and cuts the text into pieces a voice can speak. */
final class VietnameseText {
    private static final String[] DIGITS = {"không", "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín"};
    private static final Pattern THOUSANDS = Pattern.compile("(?<![\\d.,])\\d{1,3}(?:(?:\\.\\d{3})+|(?:,\\d{3}){2,})(?![\\d])");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final String[][] RULES = {
            {"(?<!\\d)(\\d{1,2}) ?(?:h|:|giờ) ?(\\d{2})(?!\\d)", "$1 giờ $2"},
            {"(?<!\\d)(\\d{1,2})h(?!\\p{L})", "$1 giờ"},
            {"(?<!\\d)(\\d{1,2})/(\\d{1,2})/(\\d{4})(?!\\d)", "$1 tháng $2 năm $3"},
            {"(?<!\\d)(\\d{1,2})/(\\d{1,2})(?![\\d/])", "$1 tháng $2"},
            {"(\\d)[.,](\\d)", "$1 phẩy $2"},
            {"(?<=[\\d\\p{L}]) ?%", " phần trăm "},
            {"(?<=\\d) ?°c?", " độ "},
            {"(?<=[\\d\\p{L}]) ?(?:vnđ|vnd|₫)(?!\\p{L})", " đồng "},
            {"(?<=\\d)đ(?!\\p{L})", " đồng "},
            {"(?<=\\d)k(?!\\p{L})", " nghìn "},
            {"(?<=\\d)tr(?!\\p{L})", " triệu "},
            {"(?<=\\d) ?kg(?!\\p{L})", " ki lô gam "},
            {"(?<=\\d) ?km(?!\\p{L})", " ki lô mét "},
            {"(?<=\\d) ?cm(?!\\p{L})", " xăng ti mét "},
            {"(?<=\\d)m(?!\\p{L})", " mét "},
            {"(?<=\\d) ?\\$", " đô la "},
            {"&", " và "},
            {"@", " a còng "},
            {"\\+", " cộng "},
            {"=", " bằng "},
            {"/", " trên "},
    };

    private VietnameseText() {
    }

    /** Pieces of at most maxLength characters, each ending with a punctuation mark. */
    static List<String> split(String text, int maxLength) {
        List<String> pieces = new ArrayList<>();
        StringBuilder piece = new StringBuilder();
        for (String sentence : normalize(text).split("(?<=[.?!]) ")) {
            while (sentence.length() > maxLength) {
                add(pieces, piece);
                int cut = sentence.lastIndexOf(", ", maxLength - 1) + 1;
                if (cut < maxLength / 3) {
                    cut = sentence.lastIndexOf(' ', maxLength);
                }
                if (cut <= 0) {
                    cut = maxLength;
                }
                add(pieces, new StringBuilder(sentence.substring(0, cut)));
                sentence = sentence.substring(cut).trim();
            }
            if (piece.length() + sentence.length() >= maxLength) {
                add(pieces, piece);
            }
            piece.append(piece.length() > 0 ? " " : "").append(sentence);
        }
        add(pieces, piece);
        return pieces;
    }

    private static void add(List<String> pieces, StringBuilder piece) {
        String text = piece.toString().trim();
        piece.setLength(0);
        if (!Pattern.compile("\\p{L}").matcher(text).find()) {
            return;
        }
        // The voice was trained this way: very short sentences always end with a full stop.
        if (text.split(" ").length < 5) {
            text = text.replaceAll("[,.?!]+$", "");
        }
        pieces.add(text.matches(".*[,.?!]") ? text : text + ".");
    }

    static String normalize(String text) {
        text = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT).replaceAll("\\s*\n\\s*", ". ");
        Matcher matcher = THOUSANDS.matcher(text);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String digits = matcher.group().replaceAll("[.,]", "");
            matcher.appendReplacement(out, digits.length() > 15 ? digits : read(Long.parseLong(digits)) + " ");
        }
        text = matcher.appendTail(out).toString();
        // A unit directly after a written-out number has lost its digit, so put the word there first.
        text = text.replaceAll(" (?:đ|vnđ|vnd|₫)(?!\\p{L})", " đồng ");
        for (String[] rule : RULES) {
            text = text.replaceAll(rule[0], rule[1]);
        }
        matcher = NUMBER.matcher(text);
        out = new StringBuffer();
        while (matcher.find()) {
            String digits = matcher.group();
            StringBuilder words = new StringBuilder(" ");
            if (digits.length() > 9 || digits.length() > 1 && digits.startsWith("0")) { // phone and account numbers
                for (char digit : digits.toCharArray()) {
                    words.append(DIGITS[digit - '0']).append(' ');
                }
            } else {
                words.append(read(Long.parseLong(digits))).append(' ');
            }
            matcher.appendReplacement(out, words.toString());
        }
        text = matcher.appendTail(out).toString();
        return text.replaceAll("[;:…()\\[\\]{}\"“”–—]", ", ")
                .replaceAll("[^\\p{L},.?! ]", " ")
                .replaceAll("[, ]*([.?!])[,.?! ]*", "$1 ") // of several marks, keep the first that ends a sentence
                .replaceAll(" *,[, ]*", ", ")
                .replaceAll("\\s+", " ")
                .replaceAll("^[,.?! ]+", "")
                .trim();
    }

    static String read(long number) {
        if (number >= 1_000_000_000) {
            long rest = number % 1_000_000_000;
            return read(number / 1_000_000_000) + " tỷ" + (rest == 0 ? "" : " " + read(rest));
        }
        if (number == 0) {
            return DIGITS[0];
        }
        StringBuilder words = new StringBuilder();
        String[] scales = {" triệu", " nghìn", ""};
        int[] groups = {(int) (number / 1_000_000), (int) (number / 1000 % 1000), (int) (number % 1000)};
        for (int i = 0; i < 3; i++) {
            if (groups[i] > 0) {
                words.append(words.length() > 0 ? " " : "").append(hundreds(groups[i], words.length() > 0)).append(scales[i]);
            }
        }
        return words.toString();
    }

    private static String hundreds(int number, boolean follows) {
        int hundred = number / 100;
        int ten = number / 10 % 10;
        int one = number % 10;
        List<String> words = new ArrayList<>();
        if (hundred > 0 || follows) {
            words.add(DIGITS[hundred] + " trăm");
        }
        if (ten > 0) {
            words.add(ten == 1 ? "mười" : DIGITS[ten] + " mươi");
        } else if (one > 0 && !words.isEmpty()) {
            words.add("lẻ");
        }
        if (one > 0) {
            words.add(one == 1 && ten > 1 ? "mốt" : one == 5 && ten > 0 ? "lăm" : DIGITS[one]);
        }
        return String.join(" ", words);
    }
}
