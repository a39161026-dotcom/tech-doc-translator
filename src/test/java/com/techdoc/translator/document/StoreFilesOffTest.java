package com.techdoc.translator.document;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.upload-dir=build/test-uploads-off",
        "app.store-files=false",
        "app.translation.async=false",
        "spring.datasource.url=jdbc:h2:mem:store-files-off;MODE=MySQL;DB_CLOSE_DELAY=-1"
})
class StoreFilesOffTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    DocumentRepository documentRepository;

    @Test
    void 저장을_끄면_원본_경로가_없고_업로드와_삭제는_정상() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "d.txt", "text/plain", "One.\n\nTwo.".getBytes());
        String body = mockMvc.perform(multipart("/api/documents").file(file))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();

        assertNull(documentRepository.findById(id).orElseThrow().getFilePath());

        mockMvc.perform(delete("/api/documents/" + id)).andExpect(status().isNoContent());
    }
}
