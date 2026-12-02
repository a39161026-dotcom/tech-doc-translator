package com.techdoc.translator.document;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextExtractorTest {

    @Test
    void txt는_그대로_읽고_BOM은_제거한다() throws Exception {
        String text = TextExtractor.extract("﻿Hello\n\nWorld".getBytes(StandardCharsets.UTF_8), "txt");
        assertEquals("Hello\n\nWorld", text);
    }

    @Test
    void pdf에서_글자를_뽑는다() throws Exception {
        byte[] pdf = PdfBuilder.build("Guide", "Spring Boot is a framework.\n\nIt makes setup easy.");
        String text = TextExtractor.extract(pdf, "pdf");
        assertTrue(text.contains("Spring Boot is a framework."), text);
        assertTrue(text.contains("It makes setup easy."), text);
    }

    @Test
    void pdf의_줄바꿈은_문장_끝에서만_문단으로_나눈다() {
        String joined = TextExtractor.joinPdfLines("This sentence is split\nacross two lines.\nNext sentence.\n");
        assertEquals("This sentence is split across two lines.\n\nNext sentence.\n\n", joined);
    }

    @Test
    void docx의_제목은_마크다운_제목으로_바뀌고_표는_한_줄씩_나온다() throws Exception {
        byte[] docx;
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFParagraph h = doc.createParagraph();
            h.setStyle("Heading1");
            h.createRun().setText("Overview");
            doc.createParagraph().createRun().setText("Body text.");
            XWPFTable table = doc.createTable(1, 2);
            table.getRow(0).getCell(0).setText("Key");
            table.getRow(0).getCell(1).setText("Value");
            doc.write(out);
            docx = out.toByteArray();
        }
        String text = TextExtractor.extract(docx, "docx");
        assertTrue(text.contains("# Overview"), text);
        assertTrue(text.contains("Body text."), text);
        assertTrue(text.contains("Key | Value"), text);
    }

    @Test
    void html은_제목_문단_목록_코드를_구분하고_script는_버린다() throws Exception {
        String html = "<html><body><script>var x=1;</script><h2>Install</h2><p>Run the command.</p>"
                + "<ul><li>First</li><li>Second</li></ul><pre>npm install\nnpm start</pre></body></html>";
        String text = TextExtractor.extract(html.getBytes(StandardCharsets.UTF_8), "html");
        assertTrue(text.contains("## Install"), text);
        assertTrue(text.contains("Run the command."), text);
        assertTrue(text.contains("- First"), text);
        assertTrue(text.contains("```\nnpm install\nnpm start\n```"), text);
        assertTrue(!text.contains("var x"), text);
    }
}
