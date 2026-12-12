package com.agrisupply.platform.controller;

import java.nio.charset.StandardCharsets;

import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import com.agrisupply.platform.service.DocumentStorage;

/** Sends a stored evidence file back under its upload name; never cached (sensitive data, SRD01-NFR-01). */
final class DocumentResponses {

    private DocumentResponses() {
    }

    static ResponseEntity<Resource> file(DocumentStorage.Download download) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(download.fileName(), StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(download.resource());
    }
}
