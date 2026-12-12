package com.nitin.invoicechecker.extract;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Chooses the extractor from configuration: EXTRACTOR=mock, GEMINI_API_KEY (free tier) or ANTHROPIC_API_KEY. */
@Configuration
public class ExtractorConfig {

    @Bean
    public Extractor extractor(ObjectMapper mapper,
                               @Value("${extractor.mode:}") String mode,
                               @Value("${gemini.api-key:}") String geminiKey,
                               @Value("${gemini.model:gemini-3.8-flash}") String geminiModel,
                               @Value("${anthropic.api-key:}") String apiKey,
                               @Value("${anthropic.model:claude-sonnet-5-5}") String model,
                               @Value("${samples.truth-dir:samples/truth}") String truthDir) {
        if ("mock".equalsIgnoreCase(mode)) {
            return new MockExtractor(mapper, Path.of(truthDir));
        }
        String cleanGemini = clean(geminiKey);
        if (!cleanGemini.isBlank()) {
            return new GeminiExtractor(mapper, cleanGemini, geminiModel);
        }
        // Copy-paste often brings a trailing space/newline or surrounding quotes along; strip them.
        String cleanKey = clean(apiKey);
        if (!cleanKey.isBlank()) {
            return new SmartExtractor(mapper, cleanKey, model);
        }
        return new Extractor() {
            @Override
            public String name() {
                return "none";
            }

            @Override
            public Map<String, Object> extract(byte[] file, String mimeType, String filename) throws ExtractionException {
                throw new ExtractionException("No extractor configured. Set GEMINI_API_KEY (free) or ANTHROPIC_API_KEY or EXTRACTOR=mock (tests only).", false);
            }
        };
    }

    private static String clean(String key) {
        return key.strip().replaceAll("^[\"']+|[\"']+$", "");
    }
}
