package com.nitin.invoicechecker.extract;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Returns the hand-written ground truth for the sample files. For tests and offline UI work ONLY:
 * it proves nothing about how well the AI reads documents.
 */
public class MockExtractor implements Extractor {
    private static final Set<String> ALLOWED = Set.of("application/pdf", "image/png", "image/jpeg");

    private final ObjectMapper mapper;
    private final Path truthDir;

    public MockExtractor(ObjectMapper mapper, Path truthDir) {
        this.mapper = mapper;
        this.truthDir = truthDir;
    }

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public Map<String, Object> extract(byte[] file, String mimeType, String filename) throws ExtractionException {
        if (!ALLOWED.contains(mimeType)) {
            throw new ExtractionException("Unsupported file type '" + mimeType + "'. Upload a PDF, PNG or JPEG.", false);
        }
        String base = filename.contains(".") ? filename.substring(0, filename.lastIndexOf('.')) : filename;
        Path path = truthDir.resolve(Path.of(base).getFileName() + ".json"); // getFileName blocks "../" tricks
        if (!Files.exists(path)) {
            throw new ExtractionException("Mock mode has no ground truth for '" + filename + "'. It only works for the files in samples/.", false);
        }
        try {
            Map<String, Object> data = mapper.readValue(Files.readString(path), new TypeReference<LinkedHashMap<String, Object>>() {
            });
            data.put("_model", "MOCK");
            return data;
        } catch (IOException e) {
            throw new ExtractionException("Could not read the mock data for '" + filename + "'.", false, e);
        }
    }
}
