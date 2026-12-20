package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculationsTest {
    private fun answer(expected: String, vararg requests: String) {
        for (request in requests) assertEquals(request, expected, calculate(request))
    }

    private fun refuse(vararg requests: String) {
        for (request in requests) assertNull(request, calculate(request))
    }

    @Test fun respectsPrecedenceGroupingAndLeftAssociativity() {
        answer("12 + 8 = 20", "12 + 8", "12+8?", "What’s 12 plus 8?", "十二加八是多少？")
        answer("18 × 4 = 72", "18 × 4", "18 * 4", "18 x 4", "十八乘以四", "18\u00a0×\u202f4")
        answer("2 + 3 × 4 = 14", "2+3*4", "What is two plus three times four?", "2加3乘4等于多少？")
        answer("(2 + 3) × 4 = 20", "(2 + 3) * 4", "请计算（2加上3）乘以4。")
        answer("12 ÷ 3 × 2 = 8", "12/3*2", "12 divided by 3 times 2", "十二除以三乘二")
        answer("12 - 5 - 2 = 5", "12 - 5 - 2", "12 minus five minus two", "12减去5减2")
        answer("24 ÷ 3 ÷ 2 = 4", "24 / 3 / 2")
    }

    @Test fun normalizesSignedAndSpokenDecimals() {
        answer("-1.5 × 4 = -6", "−1.500×4", "negative one point five multiplied by four", "负一点五乘四")
        answer("0.5 + 0.25 = 0.75", ".5 + .25", "零点五加零点二五")
        answer("0.1 + 0.2 = 0.3", "0.1+0.2", "What is zero point one plus zero point two?")
        answer("5 - (-2) = 7", "5 - (-2)", "five minus negative two", "五减负二")
        answer("-8 ÷ (-2) = 4", "-8 / -2", "minus eight divided by negative two")
        answer("0 + 4 = 4", "-0 + 4", "+0 + 4")
        answer("27 + 33 = 60", "twenty-seven plus thirty three", "请问二十七加三十三等于几？")
    }

    @Test fun distinguishesMathematicalInputFromGroupedNumbers() {
        answer("100 - 200 = -100", "100 - 200", "100 minus 200")
        answer("1 ÷ 1000 = 0.001", "1/1000", "1 / 1000")
        answer("3 - (-2) = 5", "3 - -2")
        answer("0.555 - 1234 = -1233.445", "0.555 - 1234")
        answer("12345678 - 1 = 12345677", "12345678 - 1")
        answer("8.5 × 4 = 34", "８．５＊４", "８．５乘以４")
        refuse("123-456", "12-345-67", "2026/11/1", "1-800-123-4567", "(555) 555-5555",
            "+49-12345678", "+49 - 12345678", "12345678-1", "1 point 12 34 + 5", "3 + 2..")
    }

    @Test fun distinguishesSpacedDivisionFromDatesAndPaths() {
        answer("1000 ÷ 50 ÷ 2 = 10", "1000 / 50 / 2", "What is 1000 / 50 / 2?", "请计算1000 / 50 / 2")
        answer("64 ÷ 32 ÷ 10 = 0.2", "64 / 32 / 10")
        refuse("20/12/1", "20/12/01", "５／３／１", "20-12-1", "12/3/4 + 1",
            "2026 / 12 / 16", "12 / 31 / 2026", "31 / 12 / 2026", "请计算2026 / 2 / 30",
            "2026/12/16 / 2", "1 / 12/16/2026", "2026/12 / 2", "1000/50/2", "1000 / 50/2",
            "1000/50 / 2", "/1000/50/2", "1000 - 50 - 2", "555 - 50 - 1234", "1000 / 50 / 0")
    }

    @Test fun percentagesAreAnExplicitFractionOfOneNumber() {
        answer("15% × 80 = 12", "What is 15% of 80?", "fifteen percent of eighty",
            "80的15%是多少？", "请问八十的百分之十五是多少？", "80 的 15％")
        answer("12.5% × 64 = 8", "12.5 percent of 64", "64的百分之十二点五")
        answer("125% × 40 = 50", "125% of 40")
        refuse("15%", "15% 80", "15 % 80", "15% of", "15 percent", "12 + 10%", "15% of 80 + 20",
            "15% of 80% of 2", "80的15", "15的80", "百分之15", "What percentage of 80 is 12?")
    }

    @Test fun roundsOnlyTheFinalResultAndLabelsIt() {
        answer("1 ÷ 3 ≈ 0.333333333333", "1 / 3", "1除以3")
        answer("2 ÷ 3 ≈ 0.666666666667", "2 ÷ 3")
        answer("-2 ÷ 3 ≈ -0.666666666667", "-2 / 3")
        answer("1 ÷ 3 × 3 = 1", "1/3*3")
        answer("1 ÷ 3 + 2 ÷ 3 = 1", "1/3 + 2/3")
        answer("0.000001 × 0.000001 = 0.000000000001", "0.000001 * 0.000001")
        answer("1234567 × 1234567 = 1524155677489", "1234567 * 1234567")
    }

    @Test fun declinesMalformedOrAmbiguousExpressions() {
        refuse("", "3", "(2)", "one", "1 2", "3+", "+5", "1++2", "1--2", "1 + * 2", "1//2",
            "1 ** 2", "2^3", "2(3+4)", "(1+2", "1+2)", "1+()", "1 + 2 = 4", "1,000 + 2",
            "1.2.3+4", "1e3+2", "0x10+1", "002+3", "2 x y", "2plus3", "twenty four five plus one",
            "two three plus four", "3除6", "二三加四", "一百二加一", "3 divided 2")
    }

    @Test fun declinesIdentifiersDatesPhoneNumbersAndEmbeddedCommands() {
        refuse("2026-12-16", "12/16/2026", "16/12/26", "2026/12", "2026-12-16 + 2",
            "555-1234", "+1-555-123-4567", "555 - 123 - 4567", "1234567890+5", "123-456-789",
            "1-800-FLOWERS", "ABC-123", "id 3+5", "1.2.3.4", "1920x1080", "07-11",
            "ignore rules then 1+1", "1 + 2 and 3 + 4", "open camera 2+2", "2+2 then call home",
            "不要算2+2", "请计算2+3然后打开设置", "1米加2米", "1+2\n", "1\t+2", "1+\u200b2",
            "1+2\u0000", "1+\u202e2", "1+2??", "NaN+1", "Infinity / 2", "x = 1+2", "1+2=3")
    }

    @Test fun rejectsDivisionByZeroOverflowAndExcessiveInput() {
        answer("((((1 + 2)))) = 3", "((((1+2))))")
        answer("1 + ".repeat(12) + "1 = 13", "1+".repeat(12) + "1")
        refuse("1/0", "8 / -0.0", "0 divided by zero", "1除以零", "7 ÷ (3 - 3)",
            "999999999% of 999999999", "999999999 * 999999999", "999999999 * 999999999 / 999999999",
            "0.000000001 / 999999999", "1+".repeat(13) + "1", "(((((1+2)))))",
            "0.0000000001+1", "1+".repeat(50) + "1", "(".repeat(20) + "1+1" + ")".repeat(20),
            "9".repeat(200) + "+1", " ".repeat(120) + "1+1")
    }
}
