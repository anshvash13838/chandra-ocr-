package com.eleventech.chandra_ocr.service;

import com.eleventech.chandra_ocr.model.DocumentType;
import com.eleventech.chandra_ocr.model.OcrResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class ChandraOcrService {

    @Value("${chandra.api.key}")
    private String apiKey;

    @Value("${chandra.api.url}")
    private String apiUrl;

    private final WebClient.Builder webClientBuilder;
    private final ObjectMapper objectMapper;
    private final LlmExtractionService llmService;

    public OcrResponse extractText(MultipartFile file,
                                   DocumentType docType) throws Exception {

        MultiValueMap<String, Object> formData = new LinkedMultiValueMap<>();
        formData.add("file", new ByteArrayResource(file.getBytes()) {
            @Override
            public String getFilename() {
                return file.getOriginalFilename();
            }
        });
        formData.add("langs", "Hindi,English,Tamil,Telugu,Kannada,Bengali,Marathi");
        formData.add("output_format", "json");

        String submitResponse = webClientBuilder.build()
                .post()
                .uri(apiUrl)
                .header("X-Api-Key", apiKey)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(formData))
                .retrieve()
                .bodyToMono(String.class)
                .block();

        JsonNode submitJson = objectMapper.readTree(submitResponse);

        if (!submitJson.path("success").asBoolean()) {
            return OcrResponse.builder()
                    .processingStatus("ERROR")
                    .errorMessage("Chandra API submission failed")
                    .build();
        }

        String checkUrl = submitJson.path("request_check_url").asText();
        return pollForResult(checkUrl, docType);
    }

    private OcrResponse pollForResult(String checkUrl,
                                      DocumentType docType) throws Exception {
        int maxAttempts = 20;

        for (int i = 0; i < maxAttempts; i++) {
            Thread.sleep(3000L);

            String response = webClientBuilder.build()
                    .get()
                    .uri(checkUrl)
                    .header("X-Api-Key", apiKey)
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            JsonNode root = objectMapper.readTree(response);
            String status = root.path("status").asText();

            if ("complete".equals(status)) {
                String rawText = extractPlainText(root);
                String htmlContent = extractHtml(root);
                double qualityScore = root.path("parse_quality_score").asDouble();
                int pageCount = root.path("page_count").asInt();

                // Step 3 — Send to LLM for field extraction
                Map<String, Object> fields = llmService.extractFields(rawText, docType);

                return OcrResponse.builder()
                        .documentType(docType.name())
                        .rawText(rawText)
                        .htmlContent(htmlContent)
                        .extractedFields(fields)
                        .parseQualityScore(qualityScore)
                        .pageCount(pageCount)
                        .processingStatus("SUCCESS")
                        .build();

            } else if ("error".equals(status)) {
                return OcrResponse.builder()
                        .processingStatus("ERROR")
                        .errorMessage(root.path("error").asText())
                        .build();
            }
        }

        return OcrResponse.builder()
                .processingStatus("ERROR")
                .errorMessage("Timed out waiting for Chandra API")
                .build();
    }

    private String extractPlainText(JsonNode root) {
        StringBuilder text = new StringBuilder();
        JsonNode children = root.path("json").path("children");
        if (children.isArray()) {
            for (JsonNode page : children) {
                for (JsonNode block : page.path("children")) {
                    String html = block.path("html").asText();
                    String plain = html
                            .replaceAll("<br/>", "\n")
                            .replaceAll("<[^>]+>", "")
                            .trim();
                    text.append(plain).append("\n");
                }
            }
        }
        return text.toString().trim();
    }

    private String extractHtml(JsonNode root) {
        StringBuilder html = new StringBuilder();
        JsonNode children = root.path("json").path("children");
        if (children.isArray()) {
            for (JsonNode page : children) {
                for (JsonNode block : page.path("children")) {
                    html.append(block.path("html").asText()).append("\n");
                }
            }
        }
        return html.toString().trim();
    }
}