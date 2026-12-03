package com.techdoc.translator.document;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDFontDescriptor;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * PDF에는 제목·목록·코드 같은 구조 정보가 없고 글자의 위치와 글꼴만 있다.
 * 줄마다 글자 크기, 글꼴(고정폭 여부), 위치를 읽어 제목(#), 코드(```), 목록(-), 표(|), 문단으로 복원한다.
 * 모두 추정이라, 2단 편집이나 복잡한 레이아웃에서는 틀릴 수 있다.
 */
final class PdfStructure {

    /**
     * 한 줄의 글자 정보. x는 줄 시작, xEnd는 줄 끝, y는 위에서 아래로 커지는 위치.
     * splitText는 가장 큰 단어 간격을 " | "로 바꾼 글(간격이 충분히 클 때만, 아니면 null). 표의 이어지는 행 판단에 쓴다.
     */
    record Line(String text, double size, boolean mono, boolean bold, boolean table,
                double x, double xEnd, double y, int page, String splitText) {}

    private enum Kind { PARAGRAPH, HEADING, LIST, TABLE, CODE }

    private static final Pattern BULLET =
            Pattern.compile("^(?:[•●▪◦‣∙·*\\-–]|\\d{1,3}[.)])\\s+\\S.*");
    private static final Pattern SYMBOL_BULLET =
            Pattern.compile("^[•●▪◦‣∙·*\\-–]\\s+");
    private static final Pattern PAGE_NUMBER =
            Pattern.compile("^(?:Page\\s+)?\\d{1,4}(?:\\s*(?:/|of)\\s*\\d{1,4})?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SENTENCE_END = Pattern.compile(".*[.!?:。]$");
    private static final String[] MONO_NAMES =
            {"mono", "courier", "consolas", "menlo", "typewriter", "fixed", "inconsolata", "lucida console"};
    private static final String[] BOLD_NAMES = {"bold", "black", "heavy"};

    private PdfStructure() {}

    static String extract(PDDocument pdf) throws IOException {
        Collector collector = new Collector();
        collector.getText(pdf);
        return assemble(collector.lines);
    }

    // ---------------------------------------------------------------- 줄 모으기

    private static final class Collector extends PDFTextStripper {
        private record Word(String text, List<TextPosition> positions) {}

        final List<Line> lines = new ArrayList<>();
        private final List<Word> words = new ArrayList<>();
        private double curY;
        private double lastEnd;
        private int page;

        Collector() throws IOException {
            super();
        }

        @Override
        protected void startPage(PDPage p) throws IOException {
            page++;
            super.startPage(p);
        }

        @Override
        protected void endPage(PDPage p) throws IOException {
            flushLine();
            super.endPage(p);
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            if (text == null || text.isBlank() || positions == null || positions.isEmpty()) {
                return;
            }
            TextPosition first = positions.get(0);
            TextPosition last = positions.get(positions.size() - 1);
            double size = first.getFontSizeInPt();
            double y = first.getYDirAdj();
            double x = first.getXDirAdj();
            if (!words.isEmpty()
                    && (Math.abs(y - curY) > Math.max(2.0, 0.5 * size) || x < lastEnd - size)) {
                flushLine();
            }
            if (words.isEmpty()) {
                curY = y;
            }
            words.add(new Word(text, positions));
            lastEnd = last.getXDirAdj() + last.getWidthDirAdj();
        }

        private void flushLine() {
            if (words.isEmpty()) {
                return;
            }
            int total = 0;
            int monoChars = 0;
            int boldChars = 0;
            double size = 0;
            for (Word w : words) {
                for (TextPosition tp : w.positions()) {
                    total++;
                    size = Math.max(size, tp.getFontSizeInPt());
                    if (isMono(tp.getFont())) {
                        monoChars++;
                    }
                    if (isBold(tp.getFont())) {
                        boldChars++;
                    }
                }
            }
            boolean mono = total > 0 && monoChars * 2 > total;
            boolean bold = total > 0 && boldChars * 10 >= total * 9;

            StringBuilder sb = new StringBuilder();
            boolean table = false;
            double prevEnd = 0;
            double lineX = 0;
            double maxGap = 0;
            double maxGapSize = 0;
            int maxGapPos = -1;
            for (Word w : words) {
                TextPosition first = w.positions().get(0);
                TextPosition last = w.positions().get(w.positions().size() - 1);
                double startX = first.getXDirAdj();
                double wordSize = first.getFontSizeInPt();
                if (sb.length() == 0) {
                    lineX = startX;
                } else {
                    double gap = startX - prevEnd;
                    if (mono) {
                        long spaces = Math.max(1, Math.round(gap / (0.6 * wordSize)));
                        sb.append(" ".repeat((int) Math.min(spaces, 40)));
                    } else if (gap > 2.0 * wordSize) {
                        sb.append(" | ");
                        table = true;
                    } else {
                        if (gap > maxGap) {
                            maxGap = gap;
                            maxGapSize = wordSize;
                            maxGapPos = sb.length();
                        }
                        sb.append(' ');
                    }
                }
                sb.append(w.text());
                prevEnd = last.getXDirAdj() + last.getWidthDirAdj();
            }
            String split = null;
            if (!mono && !table && maxGapPos > 0 && maxGap >= 0.6 * maxGapSize) {
                split = sb.substring(0, maxGapPos) + " | " + sb.substring(maxGapPos + 1);
            }
            lines.add(new Line(sb.toString(), size, mono, bold, table, lineX, prevEnd, curY, page, split));
            words.clear();
        }

        private static boolean isMono(PDFont font) {
            if (font == null) {
                return false;
            }
            String name = nameOf(font);
            for (String m : MONO_NAMES) {
                if (name.contains(m)) {
                    return true;
                }
            }
            PDFontDescriptor d = font.getFontDescriptor();
            return d != null && d.isFixedPitch();
        }

        private static boolean isBold(PDFont font) {
            if (font == null) {
                return false;
            }
            String name = nameOf(font);
            for (String b : BOLD_NAMES) {
                if (name.contains(b)) {
                    return true;
                }
            }
            return false;
        }

        private static String nameOf(PDFont font) {
            String n = font.getName();
            return n == null ? "" : n.replaceFirst("^[A-Z]{6}\\+", "").toLowerCase(Locale.ROOT);
        }
    }

    // ---------------------------------------------------------------- 구조 복원

    private static final class Builder {
        final List<String> blocks = new ArrayList<>();
        Kind kind;
        int level;
        StringBuilder text = new StringBuilder();
        List<Line> code = new ArrayList<>();

        void start(Kind k) {
            flush();
            kind = k;
        }

        void flush() {
            if (kind == null) {
                return;
            }
            if (kind == Kind.CODE) {
                blocks.add(renderCode(code));
            } else if (text.length() > 0) {
                blocks.add(text.toString().strip());
            }
            kind = null;
            level = 0;
            text = new StringBuilder();
            code = new ArrayList<>();
        }
    }

    static String assemble(List<Line> raw) {
        List<Line> lines = dropPageNumbers(raw);
        if (lines.isEmpty()) {
            return "";
        }
        double body = bodySize(lines);
        double left = Double.MAX_VALUE;
        double right = 0;
        for (Line l : lines) {
            if (!l.mono()) {
                left = Math.min(left, l.x());
                right = Math.max(right, l.xEnd());
            }
        }
        double width = right - left;

        Builder b = new Builder();
        Line prev = null;
        for (Line l : lines) {
            boolean samePage = prev != null && prev.page() == l.page();
            boolean bigGap = samePage
                    && Math.abs(l.y() - prev.y()) > 1.5 * Math.max(prev.size(), l.size());
            boolean tableRow = b.kind == Kind.TABLE && samePage && l.splitText() != null && !l.mono()
                    && Math.abs(l.y() - prev.y()) <= 2.2 * Math.max(prev.size(), l.size());
            if (tableRow) {
                b.text.append('\n').append(l.splitText());
                prev = l;
                continue;
            }
            Kind k = classify(l, body, left);

            if (k == Kind.CODE) {
                if (b.kind != Kind.CODE) {
                    b.start(Kind.CODE);
                }
                b.code.add(l);
            } else if (k == Kind.HEADING) {
                int level = headingLevel(l, body);
                if (b.kind == Kind.HEADING && b.level == level && !bigGap) {
                    b.text.append(' ').append(l.text());
                } else {
                    b.start(Kind.HEADING);
                    b.level = level;
                    b.text.append("#".repeat(level)).append(' ').append(l.text());
                }
            } else if (k == Kind.TABLE) {
                if (b.kind != Kind.TABLE) {
                    b.start(Kind.TABLE);
                } else {
                    b.text.append('\n');
                }
                b.text.append(l.text());
            } else if (k == Kind.LIST) {
                boolean symbol = BULLET.matcher(l.text()).matches();
                boolean wrapped = b.kind == Kind.LIST && !symbol && !bigGap
                        && prev.xEnd() >= left + 0.85 * width;
                if (wrapped) {
                    b.text.append(' ').append(l.text());
                } else {
                    if (b.kind != Kind.LIST) {
                        b.start(Kind.LIST);
                    } else {
                        b.text.append('\n');
                    }
                    b.text.append(symbol ? SYMBOL_BULLET.matcher(l.text()).replaceFirst("- ") : "- " + l.text());
                }
            } else {
                if (b.kind == Kind.PARAGRAPH && !bigGap && !endsParagraph(prev, left, width)) {
                    appendJoined(b.text, l.text());
                } else {
                    b.start(Kind.PARAGRAPH);
                    b.text.append(l.text());
                }
            }
            prev = l;
        }
        b.flush();
        return String.join("\n\n", b.blocks) + "\n\n";
    }

    private static Kind classify(Line l, double body, double left) {
        if (l.mono()) {
            return Kind.CODE;
        }
        if (l.table()) {
            return Kind.TABLE;
        }
        if (isHeading(l, body)) {
            return Kind.HEADING;
        }
        if (BULLET.matcher(l.text()).matches() || l.x() > left + 1.5 * body) {
            return Kind.LIST;
        }
        return Kind.PARAGRAPH;
    }

    private static boolean isHeading(Line l, double body) {
        String t = l.text();
        if (l.size() >= body * 1.12 && t.length() <= 150 && !t.endsWith(".")) {
            return true;
        }
        return l.bold() && l.size() >= body * 0.95 && t.length() <= 80
                && !t.endsWith(".") && !t.endsWith(",") && !BULLET.matcher(t).matches();
    }

    private static int headingLevel(Line l, double body) {
        double ratio = l.size() / body;
        if (ratio >= 1.8) {
            return 1;
        }
        if (ratio >= 1.35) {
            return 2;
        }
        return 3;
    }

    /** 가장 많은 글자가 쓰인 글자 크기를 본문 크기로 본다. */
    private static double bodySize(List<Line> lines) {
        Map<Long, Integer> weight = new HashMap<>();
        for (Line l : lines) {
            if (!l.mono()) {
                weight.merge(Math.round(l.size() * 2), l.text().length(), Integer::sum);
            }
        }
        long best = 0;
        int bestWeight = -1;
        for (Map.Entry<Long, Integer> e : weight.entrySet()) {
            if (e.getValue() > bestWeight) {
                best = e.getKey();
                bestWeight = e.getValue();
            }
        }
        return bestWeight < 0 ? lines.get(0).size() : best / 2.0;
    }

    /** 마침표 등으로 끝나고 줄이 짧으면 문단의 마지막 줄로 본다. */
    private static boolean endsParagraph(Line prev, double left, double width) {
        if (prev == null || width <= 0) {
            return false;
        }
        return SENTENCE_END.matcher(prev.text()).matches() && prev.xEnd() < left + 0.85 * width;
    }

    private static void appendJoined(StringBuilder sb, String next) {
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) == '-'
                && !next.isEmpty() && Character.isLowerCase(next.charAt(0))) {
            sb.setLength(sb.length() - 1);
        } else {
            sb.append(' ');
        }
        sb.append(next);
    }

    private static List<Line> dropPageNumbers(List<Line> raw) {
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            Line l = raw.get(i);
            boolean edge = i == raw.size() - 1 || raw.get(i + 1).page() != l.page()
                    || i == 0 || raw.get(i - 1).page() != l.page();
            if (edge && PAGE_NUMBER.matcher(l.text().strip()).matches()) {
                continue;
            }
            out.add(l);
        }
        return out;
    }

    private static String renderCode(List<Line> code) {
        double minX = Double.MAX_VALUE;
        double size = 0;
        for (Line l : code) {
            minX = Math.min(minX, l.x());
            size = Math.max(size, l.size());
        }
        double charWidth = 0.6 * Math.max(size, 1);
        StringBuilder sb = new StringBuilder("```\n");
        for (Line l : code) {
            long indent = Math.max(0, Math.min(40, Math.round((l.x() - minX) / charWidth)));
            sb.append(" ".repeat((int) indent)).append(l.text()).append('\n');
        }
        return sb.append("```").toString();
    }
}
