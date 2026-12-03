package com.techdoc.translator.document;

import com.techdoc.translator.document.PdfStructure.Line;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PdfStructureTest {

    private static Line text(String t, double size, double y, double xEnd) {
        return new Line(t, size, false, false, false, 50, xEnd, y, 1);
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
    void 고정폭_글꼴_줄은_코드_블록으로_묶이고_들여쓰기가_유지된다() {
        List<Line> lines = List.of(
                text("Run this code.", 12, 50, 150),
                new Line("public void run() {", 10, true, false, false, 60, 200, 80, 1),
                new Line("go();", 10, true, false, false, 72, 120, 92, 1),
                new Line("}", 10, true, false, false, 60, 66, 104, 1));
        assertEquals("Run this code.\n\n```\npublic void run() {\n  go();\n}\n```\n\n",
                PdfStructure.assemble(lines));
    }

    @Test
    void 목록과_표는_줄을_유지한다() {
        List<Line> lines = List.of(
                text("• First item", 12, 50, 150),
                text("• Second item", 12, 65, 160),
                new Line("Key | Value", 12, false, false, true, 50, 200, 120, 1),
                new Line("a | b", 12, false, false, true, 50, 200, 140, 1));
        assertEquals("- First item\n- Second item\n\nKey | Value\na | b\n\n",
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
}
