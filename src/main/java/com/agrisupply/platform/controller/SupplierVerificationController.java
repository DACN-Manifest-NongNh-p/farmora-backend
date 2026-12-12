package com.agrisupply.platform.controller;

import java.util.List;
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

import com.agrisupply.platform.dto.VerificationDtos.AreaRequest;
import com.agrisupply.platform.dto.VerificationDtos.AreaView;
import com.agrisupply.platform.dto.VerificationDtos.SupplierProfileRequest;
import com.agrisupply.platform.dto.VerificationDtos.SupplierProfileView;
import com.agrisupply.platform.service.ProductionAreaService;
import com.agrisupply.platform.service.SupplierVerificationService;

/** The signed-in supplier's identity profile and production areas (SRD01-F02, F03, F06). */
@RestController
@RequestMapping("/api/supplier")
@PreAuthorize("hasRole('SUPPLIER')")
public class SupplierVerificationController {

    private final SupplierVerificationService identity;
    private final ProductionAreaService areas;
    private final com.agrisupply.platform.service.SupplierSubmissionService submission;

    public SupplierVerificationController(SupplierVerificationService identity, ProductionAreaService areas,
                                          com.agrisupply.platform.service.SupplierSubmissionService submission) {
        this.identity = identity;
        this.areas = areas;
        this.submission = submission;
    }

    /** Sends the identity and every production area still to send, together. */
    @PostMapping("/submit")
    public com.agrisupply.platform.dto.VerificationDtos.SupplierSubmission submitAll(@AuthenticationPrincipal Jwt jwt) {
        return submission.submit(jwt);
    }

    @GetMapping("/profile")
    public SupplierProfileView profile(@AuthenticationPrincipal Jwt jwt) {
        return identity.profile(jwt);
    }

    @PutMapping("/profile")
    public SupplierProfileView update(@AuthenticationPrincipal Jwt jwt, @RequestBody SupplierProfileRequest request) {
        return identity.update(jwt, request);
    }

    @PostMapping("/profile/submit")
    public SupplierProfileView submit(@AuthenticationPrincipal Jwt jwt) {
        return identity.submit(jwt);
    }

    @PostMapping(value = "/profile/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SupplierProfileView upload(@AuthenticationPrincipal Jwt jwt, @RequestParam("documentType") String documentType,
                                      @RequestPart("file") MultipartFile file) {
        return identity.upload(jwt, documentType, file);
    }

    @PostMapping(value = "/profile/documents", consumes = MediaType.APPLICATION_JSON_VALUE)
    public SupplierProfileView declare(@AuthenticationPrincipal Jwt jwt,
                                       @RequestBody com.agrisupply.platform.dto.VerificationDtos.DeclaredDocumentRequest request) {
        return identity.declare(jwt, request.documentType(), request.fields());
    }

    @DeleteMapping("/profile/documents/{documentId}")
    public SupplierProfileView removeDocument(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID documentId) {
        return identity.removeDocument(jwt, documentId);
    }

    @GetMapping("/profile/documents/{documentId}/file")
    public ResponseEntity<Resource> document(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID documentId) {
        return DocumentResponses.file(identity.download(jwt, documentId));
    }

    @GetMapping("/areas")
    public List<AreaView> areas(@AuthenticationPrincipal Jwt jwt) {
        return areas.list(jwt);
    }

    @PostMapping("/areas")
    public AreaView create(@AuthenticationPrincipal Jwt jwt, @RequestBody AreaRequest request) {
        return areas.create(jwt, request);
    }

    @GetMapping("/areas/{id}")
    public AreaView area(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return areas.get(jwt, id);
    }

    @PutMapping("/areas/{id}")
    public AreaView updateArea(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AreaRequest request) {
        return areas.update(jwt, id, request);
    }

    @PostMapping("/areas/{id}/submit")
    public AreaView submitArea(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return areas.submit(jwt, id);
    }

    @PostMapping(value = "/areas/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AreaView uploadAreaDocument(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                       @RequestParam("documentType") String documentType,
                                       @RequestPart("file") MultipartFile file) {
        return areas.upload(jwt, id, documentType, file);
    }

    @PostMapping(value = "/areas/{id}/documents", consumes = MediaType.APPLICATION_JSON_VALUE)
    public AreaView declareAreaDocument(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                        @RequestBody com.agrisupply.platform.dto.VerificationDtos.DeclaredDocumentRequest request) {
        return areas.declare(jwt, id, request.documentType(), request.fields());
    }

    @DeleteMapping("/areas/{id}/documents/{documentId}")
    public AreaView removeAreaDocument(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID documentId) {
        return areas.removeDocument(jwt, id, documentId);
    }

    @GetMapping("/areas/{id}/documents/{documentId}/file")
    public ResponseEntity<Resource> areaDocument(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                                 @PathVariable UUID documentId) {
        return DocumentResponses.file(areas.download(jwt, id, documentId));
    }
}
