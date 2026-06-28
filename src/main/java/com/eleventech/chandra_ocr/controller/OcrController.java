package com.eleventech.chandra_ocr.controller;

import com.eleventech.chandra_ocr.model.DocumentType;
import com.eleventech.chandra_ocr.model.OcrResponse;
import com.eleventech.chandra_ocr.service.ChandraOcrService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/chandra")
@RequiredArgsConstructor
public class OcrController {

    private final ChandraOcrService chandraOcrService;

    @PostMapping(
            value = "/ocr",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<OcrResponse> processDocument(
            @RequestParam("file") MultipartFile file,
            @RequestParam("documentType") DocumentType documentType) {

        if (file.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(OcrResponse.builder()
                            .processingStatus("ERROR")
                            .errorMessage("Please upload a file.")
                            .build());
        }

        try {
            OcrResponse result = chandraOcrService.extractText(file, documentType);
            return ResponseEntity.ok(result);

        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(OcrResponse.builder()
                            .processingStatus("ERROR")
                            .errorMessage("Processing failed: " + e.getMessage())
                            .build());
        }
    }
}