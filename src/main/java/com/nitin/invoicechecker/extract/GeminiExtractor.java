package com.nitin.invoicechecker.extract;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public class GeminiExtractor implements Extractor {
    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final Set<String> ALLOWED = Set.of("application/pdf", "image/png", "image/jpeg");
    private static final long MAX_INLINE_BYTES = 14L * 1024 * 1024;

    private final ObjectMapper mapper;
    private final String apiKey;
    private final String model;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final String systemPrompt;
    private final String schemaText;

    public GeminiExtractor(ObjectMapper mapper, String apiKey, String model) {
        this.mapper = mapper;
        this.apiKey = apiKey;
        this.model = model;
        try {
            this.systemPrompt = resource("/claude/system.txt");
            this.schemaText = mapper.readTree(resource("/claude/tool.json")).path("input_schema").toPrettyString();
        } catch (IOException e) {
            throw new IllegalStateException("Missing claude/tool.json or claude/system.txt on the classpath", e);
        }
    }

    @Override
    public String name() {
        return "gemini";
    }

    @Override
    public Map<String, Object> extract(byte[] file, String mimeType, String filename) throws ExtractionException {
        if (!ALLOWED.contains(mimeType)) {
            throw new ExtractionException("Unsupported file type '" + mimeType + "'. Upload a PDF, PNG or JPEG.", false);
        }
        if (file.length > MAX_INLINE_BYTES) {
            throw new ExtractionException("File too large for the AI service (limit about 14 MB).", false);
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(BASE + model + ":generateContent"))
                    .timeout(Duration.ofSeconds(90))
                    .header("content-type", "application/json")
                    .header("x-goog-api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(buildBody(file, mimeType)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int code = response.statusCode();
            if (code == 429) {
                throw new ExtractionException("The free AI quota is used up for now (HTTP 429). Wait a minute and retry.", true);
            }
            if (code / 100 != 2) {
                throw new ExtractionException("The AI service returned an error (HTTP " + code + "): "
                        + abbreviate(response.body()), true);
            }
            return parse(response.body());
        } catch (IOException e) {
            throw new ExtractionException("Could not reach the AI service: " + e.getMessage(), true, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExtractionException("The request was interrupted.", true, e);
        }
    }

    String buildBody(byte[] file, String mimeType) {
        ObjectNode root = mapper.createObjectNode();
        root.putObject("system_instruction").putArray("parts").addObject().put("text", systemPrompt);

        ObjectNode content = root.putArray("contents").addObject();
        content.put("role", "user");
        var parts = content.putArray("parts");
        ObjectNode inline = parts.addObject().putObject("inline_data");
        inline.put("mime_type", mimeType);
        inline.put("data", Base64.getEncoder().encodeToString(file));
        parts.addObject().put("text",
                "Record this document. Reply with ONE JSON object only (no markdown, no commentary) that follows this "
                        + "JSON Schema exactly. Use null for anything not printed; never guess.\n" + schemaText);

        ObjectNode gen = root.putObject("generationConfig");
        gen.put("responseMimeType", "application/json");
        gen.put("temperature", 0);
        return root.toString();
    }

    Map<String, Object> parse(String responseBody) throws ExtractionException {
        try {
            JsonNode text = mapper.readTree(responseBody).path("candidates").path(0).path("content").path("parts").path(0).path("text");
            if (text.isMissingNode() || text.asText().isBlank()) {
                throw new ExtractionException("The AI did not return any data (it may have refused the file). Try again or enter the invoice by hand.", true);
            }
            String json = text.asText().strip();
            if (json.startsWith("```")) {
                json = json.replaceFirst("^```[a-zA-Z]*\\s*", "").replaceFirst("\\s*```$", "");
            }
            Map<String, Object> data = mapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {
            });
            data.putIfAbsent("line_items", new ArrayList<>());
            data.putIfAbsent("warnings", new ArrayList<>());
            data.putIfAbsent("confidence", new LinkedHashMap<>());
            data.put("_model", model);
            return data;
        } catch (IOException e) {
            throw new ExtractionException("The AI returned something unreadable.", true, e);
        }
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = GeminiExtractor.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("not found: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String abbreviate(String s) {
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }
}
