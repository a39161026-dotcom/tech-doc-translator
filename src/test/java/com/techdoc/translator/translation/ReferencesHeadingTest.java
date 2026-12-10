package com.techdoc.translator.translation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReferencesHeadingTest {

    @Test
    void 참고문헌_제목을_알아본다() {
        assertTrue(TranslationService.isReferencesHeading("### REFERENCES"));
        assertTrue(TranslationService.isReferencesHeading("## References"));
        assertTrue(TranslationService.isReferencesHeading("# 5. Bibliography"));
        assertTrue(TranslationService.isReferencesHeading("## Works Cited"));
        assertTrue(TranslationService.isReferencesHeading("## 참고 문헌"));
    }

    @Test
    void 본문_문장이나_다른_제목은_참고문헌이_아니다() {
        assertFalse(TranslationService.isReferencesHeading("References are listed below."));
        assertFalse(TranslationService.isReferencesHeading("### References and notes on method"));
        assertFalse(TranslationService.isReferencesHeading("REFERENCES"));
        assertFalse(TranslationService.isReferencesHeading("## 4. CONCLUSION"));
        assertFalse(TranslationService.isReferencesHeading(null));
    }
}
