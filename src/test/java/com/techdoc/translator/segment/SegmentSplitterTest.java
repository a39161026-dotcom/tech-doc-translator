package com.techdoc.translator.segment;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SegmentSplitterTest {

    @Test
    void 빈_줄로_문단을_나눈다() {
        List<String> result = SegmentSplitter.split("First paragraph.\nstill first.\n\nSecond paragraph.");
        assertEquals(List.of("First paragraph.\nstill first.", "Second paragraph."), result);
    }

    @Test
    void 연속된_빈_줄과_앞뒤_공백은_무시한다() {
        List<String> result = SegmentSplitter.split("\n\n  A  \n\n\n\nB\n\n");
        assertEquals(List.of("A", "B"), result);
    }

    @Test
    void 코드_블록_안의_빈_줄은_나누지_않는다() {
        String text = "Intro\n\n```java\nint a = 1;\n\nint b = 2;\n```\n\nOutro";
        List<String> result = SegmentSplitter.split(text);
        assertEquals(3, result.size());
        assertTrue(result.get(1).contains("int a = 1;\n\nint b = 2;"));
    }

    @Test
    void CRLF도_처리한다() {
        assertEquals(List.of("A", "B"), SegmentSplitter.split("A\r\n\r\nB"));
    }

    @Test
    void 빈_입력은_빈_목록() {
        assertTrue(SegmentSplitter.split("  \n ").isEmpty());
        assertTrue(SegmentSplitter.split(null).isEmpty());
    }

    @Test
    void 한_줄로_이어진_긴_문단은_문장_단위로_나누고_순서와_내용을_유지한다() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 200; i++) {
            if (i > 1) {
                sb.append(' ');
            }
            sb.append("Sentence number ").append(i).append(" ends here.");
        }
        String original = sb.toString();
        assertTrue(original.length() > SegmentSplitter.MAX_SEGMENT_CHARS * 3);

        List<String> result = SegmentSplitter.split(original);

        assertTrue(result.size() > 1);
        result.forEach(piece -> assertTrue(piece.length() <= SegmentSplitter.MAX_SEGMENT_CHARS));
        assertEquals(original, String.join(" ", result));
    }

    @Test
    void 빈_줄_없이_줄바꿈만_있는_긴_문단은_줄_단위로_나눈다() {
        List<String> lines = new java.util.ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            lines.add("L" + i + ":" + "abcdefghij".repeat(9));
        }
        String original = String.join("\n", lines);
        assertTrue(original.length() > SegmentSplitter.MAX_SEGMENT_CHARS * 2);

        List<String> result = SegmentSplitter.split(original);

        assertTrue(result.size() > 1);
        result.forEach(piece -> assertTrue(piece.length() <= SegmentSplitter.MAX_SEGMENT_CHARS));
        assertEquals(original, String.join("\n", result));
    }

    @Test
    void 공백이_없는_아주_긴_글자는_최대_길이에서_자른다() {
        List<String> result = SegmentSplitter.split("a".repeat(3000));

        assertEquals(3, result.size());
        result.forEach(piece -> assertTrue(piece.length() <= SegmentSplitter.MAX_SEGMENT_CHARS));
        assertEquals(3000, result.stream().mapToInt(String::length).sum());
    }

    @Test
    void 긴_문단을_나눠도_앞뒤_문단의_순서는_유지된다() {
        String longParagraph = ("Word ".repeat(40) + "end. ").repeat(20).trim();
        List<String> result = SegmentSplitter.split("Head\n\n" + longParagraph + "\n\nTail");

        assertEquals("Head", result.get(0));
        assertEquals("Tail", result.get(result.size() - 1));
        assertTrue(result.size() > 3);
    }

    @Test
    void 길이_제한을_넘는_코드_블록은_나누지_않는다() {
        String code = "```\n" + "x = 1;\n".repeat(500) + "```";
        assertTrue(code.length() > SegmentSplitter.MAX_SEGMENT_CHARS);

        List<String> result = SegmentSplitter.split(code);

        assertEquals(1, result.size());
        assertFalse(result.get(0).isEmpty());
    }
}
