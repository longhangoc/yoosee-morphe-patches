package io.yooseemod.extension;

/** Run main() to check how text is written out. */
final class VietnameseTextCheck {
    public static void main(String[] args) {
        check("Con ơi, 7 giờ 30 rồi!", "con ơi, bảy giờ ba mươi rồi!");
        check("7h30, 8:05, 9h", "bảy giờ ba mươi, tám giờ không năm, chín giờ");
        check("Ngày 20/11/2026", "ngày hai mươi tháng mười một năm hai nghìn không trăm hai mươi sáu");
        check("1.250.000đ và 200k", "một triệu hai trăm năm mươi nghìn đồng và hai trăm nghìn");
        check("3,5kg, giảm 15%", "ba phẩy năm ki lô gam, giảm mười lăm phần trăm");
        check("Gọi 0912 hoặc 21, 105, 1001", "gọi không chín một hai hoặc hai mươi mốt, một trăm lẻ năm, một nghìn không trăm lẻ một");
        check("2.000.000.000", "hai tỷ");
        check("Ai đó?!... (shipper)\nĐể đấy", "ai đó? shipper. để đấy");
        check("🙂 *ok*", "ok");
        if (!VietnameseText.split("🙂 ... !", 140).isEmpty()) {
            throw new AssertionError("nothing to say");
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            text.append(i % 7 == 6 ? "xin chào, " : "xin chào ");
        }
        int words = 0;
        for (String piece : VietnameseText.split(text + "x".repeat(300), 140)) {
            if (piece.length() > 142 || !piece.matches(".*[.,?!]")) {
                throw new AssertionError("bad piece: " + piece);
            }
            words += piece.split("chào", -1).length - 1;
        }
        if (words != 60) {
            throw new AssertionError("lost words: " + words);
        }
        System.out.println("OK");
    }

    private static void check(String text, String expected) {
        String actual = VietnameseText.normalize(text);
        if (!actual.equals(expected)) {
            throw new AssertionError(text + " became " + actual);
        }
    }
}
