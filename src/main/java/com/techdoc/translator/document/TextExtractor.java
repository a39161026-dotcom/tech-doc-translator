package com.techdoc.translator.document;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 업로드된 파일에서 텍스트를 뽑아 낸다. 결과는 빈 줄로 문단이 나뉜 텍스트이고,
 * 제목은 마크다운(#)으로 표시해서 기존 번역·PDF·docx 출력 흐름을 그대로 쓴다.
 * 번역 모델(LLM)은 파일 형식을 몰라도 되고, 여기서 만든 텍스트만 받는다.
 */
final class TextExtractor {

    static final List<String> SUPPORTED = List.of("txt", "md", "pdf", "docx", "html", "htm");

    private static final Pattern DOCX_HEADING = Pattern.compile("(?i)^heading\\s*([1-6])$");
    private static final String BLOCKS = "h1,h2,h3,h4,h5,h6,p,li,pre,tr";

    private TextExtractor() {}

    static String extract(byte[] bytes, String extension) throws IOException {
        return switch (extension) {
            case "pdf" -> fromPdf(bytes);
            case "docx" -> fromDocx(bytes);
            case "html", "htm" -> fromHtml(new String(bytes, StandardCharsets.UTF_8));
            default -> fromPlain(bytes);
        };
    }

    private static String fromPlain(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        return text.startsWith("﻿") ? text.substring(1) : text;
    }

    /** PDF는 문단 정보가 없어서, 줄이 문장 부호로 끝나지 않으면 다음 줄과 이어 붙이는 방식으로 문단을 복원한다. */
    private static String fromPdf(byte[] bytes) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return joinPdfLines(stripper.getText(pdf));
        }
    }

    static String joinPdfLines(String raw) {
        StringBuilder out = new StringBuilder();
        StringBuilder para = new StringBuilder();
        for (String line : raw.split("\\R")) {
            String t = line.strip();
            if (t.isEmpty()) {
                flush(para, out);
                continue;
            }
            if (para.length() > 0) {
                para.append(para.charAt(para.length() - 1) == '-' ? "" : " ");
            }
            para.append(t);
            if (t.matches(".*[.!?:;。]$")) {
                flush(para, out);
            }
        }
        flush(para, out);
        return out.toString();
    }

    private static void flush(StringBuilder para, StringBuilder out) {
        if (para.length() > 0) {
            out.append(para).append("\n\n");
            para.setLength(0);
        }
    }

    private static String fromDocx(byte[] bytes) throws IOException {
        StringBuilder out = new StringBuilder();
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            for (IBodyElement element : doc.getBodyElements()) {
                if (element instanceof XWPFParagraph p) {
                    String text = p.getText().strip();
                    if (text.isEmpty()) {
                        continue;
                    }
                    Matcher m = p.getStyle() == null ? null : DOCX_HEADING.matcher(p.getStyle());
                    if (m != null && m.matches()) {
                        text = "#".repeat(Integer.parseInt(m.group(1))) + " " + text;
                    }
                    out.append(text).append("\n\n");
                } else if (element instanceof XWPFTable table) {
                    for (XWPFTableRow row : table.getRows()) {
                        StringBuilder line = new StringBuilder();
                        for (XWPFTableCell cell : row.getTableCells()) {
                            if (line.length() > 0) {
                                line.append(" | ");
                            }
                            line.append(cell.getText().strip().replaceAll("\\s+", " "));
                        }
                        if (line.length() > 0) {
                            out.append(line).append("\n\n");
                        }
                    }
                }
            }
        }
        return out.toString();
    }

    private static String fromHtml(String html) {
        org.jsoup.nodes.Document doc = Jsoup.parse(html);
        doc.select("script,style,nav,header,footer,noscript").remove();
        StringBuilder out = new StringBuilder();
        for (Element el : doc.select(BLOCKS)) {
            if (!el.children().select(BLOCKS).isEmpty()) {
                continue; // 안쪽에 더 작은 블록이 있으면 그쪽에서 처리한다
            }
            String tag = el.tagName();
            if (tag.equals("pre")) {
                out.append("```\n").append(el.wholeText().strip()).append("\n```\n\n");
                continue;
            }
            String text;
            if (tag.equals("tr")) {
                text = String.join(" | ", el.select("th,td").eachText());
            } else {
                text = el.text().strip();
            }
            if (text.isEmpty()) {
                continue;
            }
            if (tag.matches("h[1-6]")) {
                text = "#".repeat(tag.charAt(1) - '0') + " " + text;
            } else if (tag.equals("li")) {
                text = "- " + text;
            }
            out.append(text).append("\n\n");
        }
        return out.toString();
    }
}
