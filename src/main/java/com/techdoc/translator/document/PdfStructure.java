package com.techdoc.translator.document;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDFontDescriptor;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
     * weakText는 글자 크기 1배 이상 벌어진 간격을 모두 " | "로 바꾼 글(없으면 null). 표 바로 옆 줄일 때만 이 글을 쓴다.
     */
    record Line(String text, double size, boolean mono, boolean bold, boolean table,
                double x, double xEnd, double y, int page, String splitText, String weakText) {
        Line(String text, double size, boolean mono, boolean bold, boolean table,
             double x, double xEnd, double y, int page, String splitText) {
            this(text, size, mono, bold, table, x, xEnd, y, page, splitText, null);
        }
    }

    /** 2단 편집 구간의 한 줄이 속한 단. index 0은 한 단(전체 폭), 1은 왼쪽 단, 2는 오른쪽 단. */
    private record Col(int index, double left, double width) {}

    private enum Kind { PARAGRAPH, HEADING, LIST, TABLE, CODE }

    private static final Pattern BULLET =
            Pattern.compile("^(?:[•●▪◦‣∙·*\\-–]|\\d{1,3}[.)])\\s+\\S.*");
    private static final Pattern SYMBOL_BULLET =
            Pattern.compile("^[•●▪◦‣∙·*\\-–]\\s+");
    private static final Pattern PAGE_NUMBER =
            Pattern.compile("^(?:Page\\s+)?\\d{1,4}(?:\\s*(?:/|of)\\s*\\d{1,4})?$", Pattern.CASE_INSENSITIVE);
    /** 논문 원고의 왼쪽 여백에 붙는 줄 번호(1, 2, 3…) 후보. */
    private static final Pattern LINE_NUMBER = Pattern.compile("^\\d{1,4}$");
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
        private double curSize;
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
            // PDFBox는 같은 높이의 글자를 한 줄로 묶는다. 왼쪽 여백의 줄 번호가 본문 줄 끝에 붙어 오면
            // 글자 위치가 뒤로 되감기므로, 거기서 잘라 번호를 별도 줄로 분리한다.
            int cut = backwardJump(positions);
            if (cut > 0) {
                List<TextPosition> head = positions.subList(0, cut);
                List<TextPosition> tail = positions.subList(cut, positions.size());
                writeString(textOf(head), head);
                writeString(textOf(tail), tail);
                return;
            }
            TextPosition first = positions.get(0);
            TextPosition last = positions.get(positions.size() - 1);
            double size = first.getFontSizeInPt();
            double y = first.getYDirAdj();
            double x = first.getXDirAdj();
            // 위·아래 첨자(NH4+, N2O 등)는 글자가 작고 기준선에서 벗어나므로,
            // 줄 안에서 가장 큰 글자 크기를 기준으로 같은 줄인지 판단한다.
            if (!words.isEmpty()
                    && (Math.abs(y - curY) > Math.max(2.0, 0.5 * Math.max(size, curSize)) || x < lastEnd - size)) {
                flushLine();
            }
            if (words.isEmpty()) {
                curY = y;
                curSize = size;
            } else {
                curSize = Math.max(curSize, size);
            }
            words.add(new Word(text, positions));
            lastEnd = last.getXDirAdj() + last.getWidthDirAdj();
        }

        private static int backwardJump(List<TextPosition> positions) {
            for (int i = 1; i < positions.size(); i++) {
                TextPosition prev = positions.get(i - 1);
                TextPosition cur = positions.get(i);
                if (cur.getXDirAdj() < prev.getXDirAdj() + prev.getWidthDirAdj() - cur.getFontSizeInPt()) {
                    return i;
                }
            }
            return -1;
        }

        private static String textOf(List<TextPosition> positions) {
            StringBuilder sb = new StringBuilder();
            for (TextPosition tp : positions) {
                sb.append(tp.getUnicode());
            }
            return sb.toString();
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
            StringBuilder weak = new StringBuilder();
            boolean weakFound = false;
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
                        String pad = " ".repeat((int) Math.min(spaces, 40));
                        sb.append(pad);
                        weak.append(pad);
                    } else if (gap > 2.0 * wordSize) {
                        sb.append(" | ");
                        weak.append(" | ");
                        table = true;
                    } else {
                        if (gap > maxGap) {
                            maxGap = gap;
                            maxGapSize = wordSize;
                            maxGapPos = sb.length();
                        }
                        sb.append(' ');
                        if (gap >= 1.0 * wordSize) {
                            weak.append(" | ");
                            weakFound = true;
                        } else {
                            weak.append(' ');
                        }
                    }
                }
                sb.append(w.text());
                weak.append(w.text());
                prevEnd = last.getXDirAdj() + last.getWidthDirAdj();
            }
            String split = null;
            if (!mono && !table && maxGapPos > 0 && maxGap >= 0.4 * maxGapSize) {
                split = sb.substring(0, maxGapPos) + " | " + sb.substring(maxGapPos + 1);
            }
            String weakText = !mono && weakFound ? weak.toString() : null;
            lines.add(new Line(sb.toString(), size, mono, bold, table, lineX, prevEnd, curY, page, split, weakText));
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
        List<Line> lines = promoteWeakTableRows(dropPageNumbers(dropLineNumbers(raw)));
        if (lines.isEmpty()) {
            return "";
        }
        double body = bodySize(lines);
        // 왼쪽 기준선은 쪽마다 가장 왼쪽 글자 위치를 구한 뒤 그 중앙값을 쓴다.
        // 표지처럼 한두 쪽만 여백이 다르면 전체 최솟값이 끌려가 본문이 전부 들여쓴 목록으로 분류되기 때문이다.
        Map<Integer, Double> pageLeft = new LinkedHashMap<>();
        double right = 0;
        for (Line l : lines) {
            if (!l.mono()) {
                pageLeft.merge(l.page(), l.x(), Math::min);
                right = Math.max(right, l.xEnd());
            }
        }
        List<Double> lefts = new ArrayList<>(pageLeft.values());
        Collections.sort(lefts);
        double left = lefts.isEmpty() ? Double.MAX_VALUE : lefts.get(lefts.size() / 2);
        double width = right - left;
        Col[] cols = columns(lines, body, left, width);
        // 줄 간격이 글자 크기의 1.6배를 넘는 원고(줄 간격 2배)는 줄마다 문단이 나뉘지 않게 문단 간격 기준을 키운다
        double pitch = medianLinePitch(lines);
        double gapLimitMin = pitch > 1.6 * body ? 1.3 * pitch : 0;

        Builder b = new Builder();
        Line prev = null;
        Col prevCol = cols[0];
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            Col c = cols[i];
            boolean samePage = prev != null && prev.page() == l.page();
            // 왼쪽 단 끝에서 오른쪽 단 시작으로 넘어갈 때는 위로 되돌아가므로 간격으로 문단을 나누지 않는다
            boolean columnSwitch = samePage && prevCol.index() == 1 && c.index() == 2;
            boolean bigGap = samePage && !columnSwitch
                    && Math.abs(l.y() - prev.y()) > Math.max(1.5 * Math.max(prev.size(), l.size()), gapLimitMin);
            boolean tableRow = b.kind == Kind.TABLE && samePage && l.splitText() != null && !l.mono()
                    && Math.abs(l.y() - prev.y()) <= 2.2 * Math.max(prev.size(), l.size());
            if (tableRow) {
                b.text.append('\n').append(l.splitText());
                prev = l;
                prevCol = c;
                continue;
            }
            Kind k = classify(l, body, c.left());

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
                        && prev.xEnd() >= prevCol.left() + 0.85 * prevCol.width();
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
                if (b.kind == Kind.PARAGRAPH && !bigGap
                        && !endsParagraph(prev, prevCol.left(), prevCol.width())) {
                    appendJoined(b.text, l.text());
                } else {
                    b.start(Kind.PARAGRAPH);
                    b.text.append(l.text());
                }
            }
            prev = l;
            prevCol = c;
        }
        b.flush();
        return String.join("\n\n", b.blocks) + "\n\n";
    }

    /** 표의 바로 위·아래 줄은 글자 크기 1배 이상 벌어진 간격도 열 구분으로 본다(열 폭이 달라 간격이 작아진 칸 보정). */
    private static List<Line> promoteWeakTableRows(List<Line> in) {
        List<Line> out = new ArrayList<>(in);
        for (int i = 1; i < out.size(); i++) {
            promoteIfNextToTable(out, i, i - 1);
        }
        for (int i = out.size() - 2; i >= 0; i--) {
            promoteIfNextToTable(out, i, i + 1);
        }
        return out;
    }

    private static void promoteIfNextToTable(List<Line> lines, int i, int neighbor) {
        Line l = lines.get(i);
        Line n = lines.get(neighbor);
        if (l.mono() || l.weakText() == null || !n.table() || n.page() != l.page()) {
            return;
        }
        if (Math.abs(l.y() - n.y()) > 2.6 * Math.max(l.size(), n.size())) {
            return;
        }
        lines.set(i, new Line(l.weakText(), l.size(), false, l.bold(), true,
                l.x(), l.xEnd(), l.y(), l.page(), null, null));
    }

    /** 페이지마다 2단 편집 구간을 찾아 줄이 어느 단에 속하는지 정한다. 찾지 못하면 모두 한 단으로 본다. */
    private static Col[] columns(List<Line> lines, double body, double left, double width) {
        Col[] cols = new Col[lines.size()];
        Arrays.fill(cols, new Col(0, left, width));
        Map<Integer, List<Integer>> byPage = new LinkedHashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            if (l.mono() || l.table() || isHeading(l, body)) {
                continue;
            }
            byPage.computeIfAbsent(l.page(), k -> new ArrayList<>()).add(i);
        }
        for (List<Integer> idx : byPage.values()) {
            markColumns(lines, idx, cols);
        }
        return cols;
    }

    private static void markColumns(List<Line> lines, List<Integer> idx, Col[] cols) {
        double pl = Double.MAX_VALUE;
        double pr = 0;
        for (int i : idx) {
            pl = Math.min(pl, lines.get(i).x());
            pr = Math.max(pr, lines.get(i).xEnd());
        }
        double pw = pr - pl;
        if (idx.size() < 4 || pw <= 0) {
            return;
        }
        // 오른쪽 단의 시작 위치: 페이지 폭의 40% 이후에서 시작하는 줄 가운데 시작 위치가 같은 줄이 가장 많은 값
        double xr = -1;
        int best = 0;
        for (int i : idx) {
            double x = lines.get(i).x();
            if (x < pl + 0.4 * pw) {
                continue;
            }
            int count = 0;
            for (int j : idx) {
                if (Math.abs(lines.get(j).x() - x) <= 3) {
                    count++;
                }
            }
            if (count > best) {
                best = count;
                xr = x;
            }
        }
        if (best < 2) {
            return;
        }
        int rightCount = 0;
        int leftCount = 0;
        double rightEnd = 0;
        double leftEnd = 0;
        double minY = Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (int i : idx) {
            Line l = lines.get(i);
            boolean inColumn = false;
            if (Math.abs(l.x() - xr) <= 3) {
                rightCount++;
                rightEnd = Math.max(rightEnd, l.xEnd());
                inColumn = true;
            } else if (Math.abs(l.x() - pl) <= 3 && l.xEnd() <= xr - 2) {
                leftCount++;
                leftEnd = Math.max(leftEnd, l.xEnd());
                inColumn = true;
            }
            if (inColumn) {
                minY = Math.min(minY, l.y());
                maxY = Math.max(maxY, l.y());
            }
        }
        // 오른쪽 단은 페이지 오른쪽 끝까지 닿아야 하고, 양쪽 단 모두 두 줄 이상이어야 2단으로 본다
        if (rightCount < 2 || leftCount < 2 || rightEnd < pr - 0.08 * pw) {
            return;
        }
        Col leftCol = new Col(1, pl, leftEnd - pl);
        Col rightCol = new Col(2, xr, rightEnd - xr);
        for (int i : idx) {
            Line l = lines.get(i);
            if (l.y() < minY - 1 || l.y() > maxY + 1) {
                continue;
            }
            if (l.x() >= xr - 3) {
                cols[i] = rightCol;
            } else if (l.xEnd() <= leftEnd + 1) {
                cols[i] = leftCol;
            }
        }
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

    /**
     * 왼쪽 여백에 줄마다 붙은 번호(숫자만 있는 줄)를 지운다. 번호가 남으면 본문에 섞여 번역이 틀어지고
     * (예: "provide 60 economically" → "60가지 이상 제공"), 본문 줄이 모두 들여쓴 목록으로 보인다.
     * 한 쪽에서 숫자만 있는 줄이 5개 이상이고 본문 줄 수의 절반 이상이며, 모두 본문보다 왼쪽에 있을 때만 지운다.
     */
    private static List<Line> dropLineNumbers(List<Line> raw) {
        List<Line> out = new ArrayList<>();
        int start = 0;
        while (start < raw.size()) {
            int end = start;
            while (end < raw.size() && raw.get(end).page() == raw.get(start).page()) {
                end++;
            }
            out.addAll(withoutLineNumbers(raw.subList(start, end)));
            start = end;
        }
        return out;
    }

    private static boolean isNumberOnly(Line l) {
        return !l.mono() && LINE_NUMBER.matcher(l.text().strip()).matches();
    }

    private static List<Line> withoutLineNumbers(List<Line> page) {
        List<Double> bodyX = new ArrayList<>();
        for (Line l : page) {
            if (!l.mono() && !isNumberOnly(l)) {
                bodyX.add(l.x());
            }
        }
        if (bodyX.size() < 3) {
            return page;
        }
        Collections.sort(bodyX);
        double bodyLeft = bodyX.get(bodyX.size() / 2);
        int count = 0;
        for (Line l : page) {
            if (isNumberOnly(l) && l.xEnd() < bodyLeft - 0.5 * l.size()) {
                count++;
            }
        }
        if (count < 5 || count < bodyX.size() / 2) {
            return page;
        }
        List<Line> kept = new ArrayList<>();
        for (Line l : page) {
            if (!(isNumberOnly(l) && l.xEnd() < bodyLeft - 0.5 * l.size())) {
                kept.add(l);
            }
        }
        return kept;
    }

    /** 같은 쪽에서 위아래로 이어지는 줄 사이 간격의 중앙값. 줄이 없으면 0. */
    private static double medianLinePitch(List<Line> lines) {
        List<Double> gaps = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            Line a = lines.get(i - 1);
            Line b = lines.get(i);
            double gap = b.y() - a.y();
            if (a.page() == b.page() && gap > 0) {
                gaps.add(gap);
            }
        }
        if (gaps.isEmpty()) {
            return 0;
        }
        Collections.sort(gaps);
        return gaps.get(gaps.size() / 2);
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
