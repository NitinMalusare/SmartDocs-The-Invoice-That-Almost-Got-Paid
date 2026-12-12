package com.nitin.invoicechecker;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "extractor.mode=mock",
        "app.password=s3cret",
        "spring.datasource.url=jdbc:h2:mem:pwtest;DB_CLOSE_DELAY=-1"})
class PasswordTest {
    @Autowired MockMvc mvc;

    @Test
    void protectedWhenPasswordSet() throws Exception {
        mvc.perform(get("/api/approved")).andExpect(status().isUnauthorized());
        mvc.perform(get("/health")).andExpect(status().isOk());
        String ok = "Basic " + Base64.getEncoder().encodeToString("anyone:s3cret".getBytes(StandardCharsets.UTF_8));
        mvc.perform(get("/api/approved").header("Authorization", ok)).andExpect(status().isOk());
        String bad = "Basic " + Base64.getEncoder().encodeToString("anyone:wrong".getBytes(StandardCharsets.UTF_8));
        mvc.perform(get("/api/approved").header("Authorization", bad)).andExpect(status().isUnauthorized());
    }
}
