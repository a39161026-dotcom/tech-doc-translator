package com.techdoc.translator.segment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 텍스트를 문단 단위로 나눈다.
 * 빈 줄을 기준으로 나누되, 마크다운 코드 블록(```) 안의 빈 줄은 나누지 않는다.
 * 한 문단이 {@link #MAX_SEGMENT_CHARS}자를 넘으면 줄 → 문장 → 공백 순으로 더 잘게 나눈다.
 * (PDF에서 뽑은 글은 빈 줄이 거의 없어 수만 자짜리 문단이 생길 수 있고, 이는 모델 한 번의 입력·출력 한도를 넘는다.)
 */
public final class SegmentSplitter {

    /** 한 세그먼트의 최대 글자 수. 번역 출력 한도(2048 토큰)에 여유를 두고 정한 값이다. */
    public static final int MAX_SEGMENT_CHARS = 1200;

    private static final Pattern SENTENCE_BREAK = Pattern.compile("(?<=[.!?])\\s+");

    private SegmentSplitter() {}

    public static List<String> split(String text) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return result;
        }

        StringBuilder current = new StringBuilder();
        boolean inFence = false;

        for (String line : text.split("\\R", -1)) {
            if (line.trim().startsWith("```")) {
                inFence = !inFence;
                current.append(line).append('\n');
                continue;
            }
            if (!inFence && line.isBlank()) {
                flush(current, result);
                continue;
            }
            current.append(line).append('\n');
        }
        flush(current, result);
        return result;
    }

    private static void flush(StringBuilder current, List<String> result) {
        String paragraph = current.toString().trim();
        if (!paragraph.isEmpty()) {
            result.addAll(limitLength(paragraph));
        }
        current.setLength(0);
    }

    /** 최대 길이를 넘는 문단을 순서를 유지한 채 나눈다. 코드 블록이 들어 있는 문단은 나누지 않는다. */
    static List<String> limitLength(String paragraph) {
        if (paragraph.length() <= MAX_SEGMENT_CHARS || paragraph.contains("```")) {
            return List.of(paragraph);
        }

        List<Unit> units = new ArrayList<>();
        for (String line : paragraph.split("\n")) {
            String stripped = line.stripTrailing();
            if (stripped.isBlank()) {
                continue;
            }
            List<String> sentences = stripped.length() <= MAX_SEGMENT_CHARS
                    ? List.of(stripped)
                    : Arrays.asList(SENTENCE_BREAK.split(stripped));
            boolean firstOfLine = true;
            for (String sentence : sentences) {
                for (String piece : hardCut(sentence)) {
                    units.add(new Unit(piece, firstOfLine ? "\n" : " "));
                    firstOfLine = false;
                }
            }
        }

        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (Unit unit : units) {
            if (current.length() > 0
                    && current.length() + unit.sep().length() + unit.text().length() > MAX_SEGMENT_CHARS) {
                result.add(current.toString().trim());
                current.setLength(0);
            }
            if (current.length() > 0) {
                current.append(unit.sep());
            }
            current.append(unit.text());
        }
        if (current.length() > 0) {
            result.add(current.toString().trim());
        }
        return result;
    }

    /** 문장 하나가 최대 길이를 넘으면 공백에서, 공백이 없으면 최대 길이에서 자른다. */
    private static List<String> hardCut(String sentence) {
        if (sentence.length() <= MAX_SEGMENT_CHARS) {
            return List.of(sentence);
        }
        List<String> pieces = new ArrayList<>();
        String rest = sentence;
        while (rest.length() > MAX_SEGMENT_CHARS) {
            int cut = rest.lastIndexOf(' ', MAX_SEGMENT_CHARS);
            if (cut < MAX_SEGMENT_CHARS / 2) {
                cut = MAX_SEGMENT_CHARS;
            }
            pieces.add(rest.substring(0, cut).strip());
            rest = rest.substring(cut).strip();
        }
        if (!rest.isEmpty()) {
            pieces.add(rest);
        }
        return pieces;
    }

    private record Unit(String text, String sep) {}
}
