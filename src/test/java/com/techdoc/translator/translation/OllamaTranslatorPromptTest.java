package com.techdoc.translator.translation;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OllamaTranslatorPromptTest {

    @Test
    void 원문에_나오는_용어만_시스템_프롬프트에_들어간다() {
        String prompt = OllamaTranslator.buildSystemPrompt(
                "Use a fetch join here.", Map.of("fetch join", "페치 조인", "lazy loading", "지연 로딩"));
        assertTrue(prompt.startsWith(OllamaTranslator.SYSTEM_PROMPT));
        assertTrue(prompt.contains("- fetch join => 페치 조인"));
        assertFalse(prompt.contains("lazy loading"));
    }

    @Test
    void 해당_용어가_없으면_기본_시스템_프롬프트_그대로다() {
        String prompt = OllamaTranslator.buildSystemPrompt("Hello world.", Map.of("fetch join", "페치 조인"));
        assertEquals(OllamaTranslator.SYSTEM_PROMPT, prompt);
    }

    @Test
    void 원문에_없는_제목을_만들지_말라는_규칙이_있다() {
        assertTrue(OllamaTranslator.SYSTEM_PROMPT.contains("Never add headings"));
    }
}
