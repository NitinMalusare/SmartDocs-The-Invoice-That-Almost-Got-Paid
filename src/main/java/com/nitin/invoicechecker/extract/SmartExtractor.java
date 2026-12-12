package com.nitin.invoicechecker.extract;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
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

/**
 * Sends the invoice to the Claude Messages API and forces a structured answer by requiring a call to
 * the {@code record_invoice} tool. The schema and system prompt live in src/main/resources/claude/.
 */
public class SmartExtractor implements Extractor {
    private static final String ENDPOINT = "https://api.anthropic.com/v1/messages";
    private static final Set<String> ALLOWED = Set.of("application/pdf", "image/png", "image/jpeg");

    private final ObjectMapper mapper;
    private final String apiKey;
    private final String model;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final JsonNode tool;
    private final String systemPrompt;

    public SmartExtractor(ObjectMapper mapper, String apiKey, String model) {
        this.mapper = mapper;
        this.apiKey = apiKey;
        this.model = model;
        try {
            this.tool = mapper.readTree(resource("/claude/tool.json"));
            this.systemPrompt = resource("/claude/system.txt");
        } catch (IOException e) {
            throw new IllegalStateException("Missing claude/tool.json or claude/system.txt on the classpath", e);
        }
    }

    @Override
    public String name() {
        return "claude";
    }

    @Override
    public Map<String, Object> extract(byte[] file, String mimeType, String filename) throws ExtractionException {
        if (!ALLOWED.contains(mimeType)) {
            throw new ExtractionException("Unsupported file type '" + mimeType + "'. Upload a PDF, PNG or JPEG.", false);
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(ENDPOINT))
                    .timeout(Duration.ofSeconds(90))
                    .header("content-type", "application/json")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01")
                    .POST(HttpRequest.BodyPublishers.ofString(buildBody(file, mimeType)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new ExtractionException("The AI service returned an error (HTTP " + response.statusCode() + "): "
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
        root.put("model", model);
        root.put("max_tokens", 4096);
        root.put("system", systemPrompt);
        root.putArray("tools").add(tool);
        root.putObject("tool_choice").put("type", "tool").put("name", "record_invoice");

        ObjectNode source = mapper.createObjectNode();
        source.put("type", "base64");
        source.put("media_type", mimeType);
        source.put("data", Base64.getEncoder().encodeToString(file));

        ObjectNode doc = mapper.createObjectNode();
        doc.put("type", "application/pdf".equals(mimeType) ? "document" : "image");
        doc.set("source", source);

        ObjectNode text = mapper.createObjectNode();
        text.put("type", "text");
        text.put("text", "Record this document.");

        ArrayNode content = mapper.createArrayNode().add(doc).add(text);
        ObjectNode message = mapper.createObjectNode();
        message.put("role", "user");
        message.set("content", content);
        root.putArray("messages").add(message);
        return root.toString();
    }

    Map<String, Object> parse(String responseBody) throws ExtractionException {
        try {
            for (JsonNode block : mapper.readTree(responseBody).path("content")) {
                if ("tool_use".equals(block.path("type").asText()) && "record_invoice".equals(block.path("name").asText())) {
                    Map<String, Object> data = mapper.convertValue(block.path("input"), new TypeReference<LinkedHashMap<String, Object>>() {
                    });
                    data.putIfAbsent("line_items", new ArrayList<>());
                    data.putIfAbsent("warnings", new ArrayList<>());
                    data.putIfAbsent("confidence", new LinkedHashMap<>());
                    data.put("_model", model);
                    return data;
                }
            }
        } catch (IOException e) {
            throw new ExtractionException("The AI returned something unreadable.", true, e);
        }
        throw new ExtractionException("The AI did not return structured data. Try again or enter the invoice by hand.", true);
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = SmartExtractor.class.getResourceAsStream(path)) {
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
