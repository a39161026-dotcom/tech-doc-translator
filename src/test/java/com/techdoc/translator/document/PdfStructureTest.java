package com.techdoc.translator.document;

import com.techdoc.translator.document.PdfStructure.Line;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PdfStructureTest {

    private static Line text(String t, double size, double y, double xEnd) {
        return new Line(t, size, false, false, false, 50, xEnd, y, 1, null);
    }

    private static Line at(String t, double x, double y, double xEnd) {
        return new Line(t, 12, false, false, false, x, xEnd, y, 1, null);
    }

    @Test
    void 큰_글자는_제목으로_분리된다() {
        List<Line> lines = List.of(
                text("Getting Started", 26, 50, 300),
                text("Spring Boot makes it easy", 13, 90, 480),
                text("to create apps.", 13, 105, 200));
        assertEquals("# Getting Started\n\nSpring Boot makes it easy to create apps.\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 마침표로_끝나는_줄은_글자가_커도_제목이_아니다() {
        List<Line> lines = List.of(
                text("Body text line one is here and it is a really long line of text", 12, 50, 500),
                text("Larger text that ends with a period.", 15, 66, 400));
        assertEquals("Body text line one is here and it is a really long line of text Larger text that ends with a period.\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 고정폭_글꼴_줄은_코드_블록으로_묶이고_들여쓰기가_유지된다() {
        List<Line> lines = List.of(
                text("Run this code.", 12, 50, 150),
                new Line("public void run() {", 10, true, false, false, 60, 200, 80, 1, null),
                new Line("go();", 10, true, false, false, 72, 120, 92, 1, null),
                new Line("}", 10, true, false, false, 60, 66, 104, 1, null));
        assertEquals("Run this code.\n\n```\npublic void run() {\n  go();\n}\n```\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 글머리_기호가_있는_목록과_표는_줄을_유지한다() {
        List<Line> lines = List.of(
                text("• First item", 12, 50, 150),
                text("• Second item", 12, 65, 160),
                new Line("Key | Value", 12, false, false, true, 50, 200, 120, 1, null),
                new Line("a | b", 12, false, false, true, 50, 200, 140, 1, null));
        assertEquals("- First item\n- Second item\n\nKey | Value\na | b\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 기호_없이_들여쓴_줄은_항목마다_목록이_된다() {
        List<Line> lines = List.of(
                at("Intro line.", 50, 50, 300),
                at("Java 17 or later", 80, 80, 200),
                at("Gradle 8 or Maven 3.9", 80, 95, 230),
                at("IntelliJ IDEA", 80, 110, 180));
        assertEquals("Intro line.\n\n- Java 17 or later\n- Gradle 8 or Maven 3.9\n- IntelliJ IDEA\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 들여쓴_줄이_오른쪽_끝까지_차면_앞_항목의_이어지는_줄이다() {
        List<Line> lines = List.of(
                at("Body paragraph that spans the full width of the page", 50, 50, 500),
                at("A long item that wraps onto the next line of text", 80, 90, 495),
                at("because it is long.", 80, 105, 190));
        assertEquals("Body paragraph that spans the full width of the page\n\n"
                        + "- A long item that wraps onto the next line of text because it is long.\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 표_다음_줄은_간격이_좁아도_행으로_이어진다() {
        List<Line> lines = List.of(
                new Line("Property | Description", 12, false, false, true, 50, 300, 50, 1, null),
                new Line("server.port The port.", 12, false, false, false, 50, 300, 74, 1,
                        "server.port | The port."));
        assertEquals("Property | Description\nserver.port | The port.\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 짧은_마지막_줄은_문단을_끝낸다() {
        List<Line> lines = List.of(
                text("This is a long line that wraps", 12, 50, 500),
                text("and ends here.", 12, 65, 150),
                text("A new paragraph starts", 12, 80, 500));
        assertEquals("This is a long line that wraps and ends here.\n\nA new paragraph starts\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 쪽_번호_줄은_버린다() {
        List<Line> lines = List.of(
                text("Body text.", 12, 50, 500),
                text("3", 12, 700, 60));
        assertEquals("Body text.\n\n", PdfStructure.assemble(lines));
    }

    @Test
    void 표_옆_줄은_열_간격이_작아도_열로_나뉜다() {
        List<Line> lines = List.of(
                new Line("Name | Purpose | Default", 10, false, false, true, 50, 300, 100, 1, null),
                new Line("@Cacheable Stores the result | Skips the method", 10, false, false, true, 50, 300, 121.5, 1,
                        null, "@Cacheable | Stores the result | Skips the method"),
                new Line("@Caching | Groups several | Applies", 10, false, false, true, 50, 300, 143, 1, null));
        assertEquals("Name | Purpose | Default\n@Cacheable | Stores the result | Skips the method\n"
                        + "@Caching | Groups several | Applies\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 표와_떨어진_줄은_간격이_커도_표_행이_되지_않는다() {
        List<Line> lines = List.of(
                new Line("Body one two three.", 10, false, false, false, 50, 400, 50, 1, null, "Body one | two three."),
                new Line("Key | Value", 10, false, false, true, 50, 300, 200, 1, null));
        assertEquals("Body one two three.\n\nKey | Value\n\n", PdfStructure.assemble(lines));
    }

    @Test
    void 두_단_문단은_왼쪽_단에서_오른쪽_단으로_이어지고_목록이_되지_않는다() {
        List<Line> lines = List.of(
                new Line("A cache is only useful when the hit ratio is high.", 12, false, false, false, 50, 250, 100, 1, null),
                new Line("Monitor hit and miss counts before and after the", 12, false, false, false, 50, 248, 114, 1, null),
                new Line("change, remove the cache if the numbers", 12, false, false, false, 50, 240, 128, 1, null),
                new Line("do not improve. Large objects use memory", 12, false, false, false, 300, 500, 100, 1, null),
                new Line("and time, so cache small values first.", 12, false, false, false, 300, 430, 114, 1, null));
        assertEquals("A cache is only useful when the hit ratio is high. Monitor hit and miss counts before and after the "
                        + "change, remove the cache if the numbers do not improve. Large objects use memory "
                        + "and time, so cache small values first.\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 두_단에서_문장이_끝난_단의_마지막_줄은_문단을_나눈다() {
        List<Line> lines = List.of(
                new Line("Left column first paragraph runs for a while here.", 12, false, false, false, 50, 250, 100, 1, null),
                new Line("and it ends here.", 12, false, false, false, 50, 150, 114, 1, null),
                new Line("Right column starts a new paragraph that is long.", 12, false, false, false, 300, 500, 100, 1, null),
                new Line("And it ends here too.", 12, false, false, false, 300, 420, 114, 1, null));
        assertEquals("Left column first paragraph runs for a while here. and it ends here.\n\n"
                        + "Right column starts a new paragraph that is long. And it ends here too.\n\n",
                PdfStructure.assemble(lines));
    }

    /** 줄 간격 20.7, 글자 크기 12인 원고. 본문은 x=70, 줄 번호는 왼쪽 여백(x=43~55)에 따로 한 줄씩 온다. */
    private static List<Line> numberedManuscript(String[] texts, double lastEnd, int firstNumber) {
        java.util.List<Line> lines = new java.util.ArrayList<>();
        for (int i = 0; i < texts.length; i++) {
            double y = 72.8 + 20.7 * i;
            double end = i == texts.length - 1 ? lastEnd : 543;
            lines.add(new Line(texts[i], 12, false, false, false, 70.8, end, y, 1, null));
            lines.add(new Line(String.valueOf(firstNumber + i), 12, false, false, false, 43, 55, y + 0.8, 1, null));
        }
        return lines;
    }

    @Test
    void 왼쪽_여백의_줄_번호는_지우고_줄_간격이_넓어도_문단으로_잇는다() {
        String[] texts = {
                "in regions with intensive livestock production managing the",
                "environmental impact of manure is a critical challenge and",
                "this study evaluates the effectiveness of integrating process",
                "intensification measures into the treatment of piggery manure",
                "to mitigate nitrogen surplus issues in the region of Flanders",
                "where the research investigates three key interventions at",
                "full scale using steady state mass balances for nitrogen and",
                "phosphorus to assess the impact of these strategies."};
        String expected = String.join(" ", texts) + "\n\n";
        assertEquals(expected, PdfStructure.assemble(numberedManuscript(texts, 300, 43)));
    }

    @Test
    void 줄_번호만_있는_빈_줄도_지우고_문단_사이_간격은_유지한다() {
        java.util.List<Line> lines = new java.util.ArrayList<>(numberedManuscript(new String[] {
                "first paragraph line one is long enough to reach the edge",
                "first paragraph line two is long enough to reach the edge",
                "first paragraph ends here."}, 250, 1));
        // 빈 줄의 번호만 한 번 더 건너뛰고(y 간격 2배) 둘째 문단
        double y0 = 72.8 + 20.7 * 4;
        lines.add(new Line("4", 12, false, false, false, 43, 55, y0 - 20.7 + 0.8, 1, null));
        for (int i = 0; i < 3; i++) {
            double y = y0 + 20.7 * i;
            lines.add(new Line(i < 2 ? "second paragraph line " + i + " is long enough to reach the edge"
                    : "second paragraph ends here.", 12, false, false, false, 70.8, i < 2 ? 543 : 250, y, 1, null));
            lines.add(new Line(String.valueOf(5 + i), 12, false, false, false, 43, 55, y + 0.8, 1, null));
        }
        assertEquals("first paragraph line one is long enough to reach the edge "
                        + "first paragraph line two is long enough to reach the edge "
                        + "first paragraph ends here.\n\n"
                        + "second paragraph line 0 is long enough to reach the edge "
                        + "second paragraph line 1 is long enough to reach the edge "
                        + "second paragraph ends here.\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 본문과_같은_열에_있는_숫자_줄은_줄_번호로_보지_않는다() {
        java.util.List<Line> lines = new java.util.ArrayList<>();
        lines.add(at("Values for the first test run are listed below.", 50, 50, 400));
        for (int i = 0; i < 6; i++) {
            lines.add(at(String.valueOf(10 + i), 50, 70 + 15 * i, 70));
        }
        lines.add(at("Those were all of the values.", 50, 170, 300));
        String out = PdfStructure.assemble(lines);
        org.junit.jupiter.api.Assertions.assertTrue(out.contains("12"), out);
        org.junit.jupiter.api.Assertions.assertTrue(out.contains("15"), out);
    }

    @Test
    void 표지처럼_한두_쪽의_여백이_달라도_본문이_목록으로_바뀌지_않는다() {
        java.util.List<Line> lines = new java.util.ArrayList<>();
        lines.add(new Line("Cover page title text", 12, false, false, false, 6, 300, 100, 1, null));
        lines.add(new Line("Cover page reference line", 12, false, false, false, 6, 300, 120, 1, null));
        for (int page = 2; page <= 3; page++) {
            lines.add(new Line("Body line one is long enough to reach the right edge of the page text",
                    12, false, false, false, 70.8, 540, 100, page, null));
            lines.add(new Line("body line two ends the paragraph here.",
                    12, false, false, false, 70.8, 300, 115, page, null));
        }
        String out = PdfStructure.assemble(lines);
        org.junit.jupiter.api.Assertions.assertFalse(out.contains("- "), out);
        org.junit.jupiter.api.Assertions.assertTrue(out.contains("Body line one is long enough"), out);
    }
}
