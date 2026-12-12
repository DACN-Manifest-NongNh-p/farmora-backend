package com.agrisupply.platform.controller;

import java.util.UUID;

import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.agrisupply.platform.dto.VerificationDtos.BuyerProfileRequest;
import com.agrisupply.platform.dto.VerificationDtos.BuyerProfileView;
import com.agrisupply.platform.service.BuyerVerificationService;

/** The signed-in buyer's profile (SRD01-F04, F06). */
@RestController
@RequestMapping("/api/buyer")
@PreAuthorize("hasRole('BUYER')")
public class BuyerVerificationController {

    private final BuyerVerificationService buyers;

    public BuyerVerificationController(BuyerVerificationService buyers) {
        this.buyers = buyers;
    }

    @GetMapping("/profile")
    public BuyerProfileView profile(@AuthenticationPrincipal Jwt jwt) {
        return buyers.profile(jwt);
    }

    @PutMapping("/profile")
    public BuyerProfileView update(@AuthenticationPrincipal Jwt jwt, @RequestBody BuyerProfileRequest request) {
        return buyers.update(jwt, request);
    }

    @PostMapping("/profile/submit")
    public BuyerProfileView submit(@AuthenticationPrincipal Jwt jwt) {
        return buyers.submit(jwt);
    }

    @PostMapping(value = "/profile/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BuyerProfileView upload(@AuthenticationPrincipal Jwt jwt, @RequestParam("documentType") String documentType,
                                   @RequestParam(value = "description", required = false) String description,
                                   @RequestPart("file") MultipartFile file) {
        return buyers.upload(jwt, documentType, description, file);
    }

    @PostMapping(value = "/profile/documents", consumes = MediaType.APPLICATION_JSON_VALUE)
    public BuyerProfileView declare(@AuthenticationPrincipal Jwt jwt,
                                    @RequestBody com.agrisupply.platform.dto.VerificationDtos.DeclaredDocumentRequest request) {
        return buyers.declare(jwt, request.documentType(), request.fields());
    }

    @DeleteMapping("/profile/documents/{documentId}")
    public BuyerProfileView removeDocument(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID documentId) {
        return buyers.removeDocument(jwt, documentId);
    }

    @GetMapping("/profile/documents/{documentId}/file")
    public ResponseEntity<Resource> document(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID documentId) {
        return DocumentResponses.file(buyers.download(jwt, documentId));
    }
}
