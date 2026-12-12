package com.agrisupply.platform.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.agrisupply.platform.dto.VerificationDtos.BuyerStageRequest;
import com.agrisupply.platform.dto.VerificationDtos.DecisionRequest;
import com.agrisupply.platform.dto.VerificationDtos.DocumentReviewRequest;
import com.agrisupply.platform.dto.VerificationDtos.InspectionResultRequest;
import com.agrisupply.platform.dto.VerificationDtos.QueueItem;
import com.agrisupply.platform.dto.VerificationDtos.ReasonRequest;
import com.agrisupply.platform.dto.VerificationDtos.SubjectDetail;
import com.agrisupply.platform.service.CoordinatorVerificationService;

/**
 * Verification work of coordinators (SRD01-F05). {kind} is suppliers (identity), areas (production area) or buyers.
 */
@RestController
@RequestMapping("/api/coordinator/verification")
@PreAuthorize("hasRole('COORDINATOR')")
public class CoordinatorVerificationController {

    private final CoordinatorVerificationService verification;

    public CoordinatorVerificationController(CoordinatorVerificationService verification) {
        this.verification = verification;
    }

    /** type: SUPPLIER_IDENTITY, PRODUCTION_AREA or BUYER; status may repeat; mine: only requests the caller took. */
    @GetMapping("/queue")
    public List<QueueItem> queue(@AuthenticationPrincipal Jwt jwt,
                                 @RequestParam(required = false) String type,
                                 @RequestParam(required = false) List<String> status,
                                 @RequestParam(defaultValue = "false") boolean mine) {
        return verification.queue(jwt, type, status == null ? List.of() : status, mine);
    }

    @GetMapping("/{kind}/{id}")
    public SubjectDetail detail(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind, @PathVariable String id) {
        return verification.detail(jwt, kind, id);
    }

    @PostMapping("/{kind}/{id}/claim")
    public SubjectDetail claim(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind, @PathVariable String id) {
        return verification.claim(jwt, kind, id);
    }

    @PostMapping("/{kind}/{id}/release")
    public SubjectDetail release(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind, @PathVariable String id) {
        return verification.release(jwt, kind, id);
    }

    /** Supplier identities and production areas. */
    @PostMapping("/{kind}/{id}/decision")
    public SubjectDetail decide(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind, @PathVariable String id,
                                @RequestBody DecisionRequest request) {
        return verification.decide(jwt, kind, id, request);
    }

    /** Buyer profiles: the business check, then the representative check. */
    @PostMapping("/buyers/{id}/stage-decision")
    public SubjectDetail decideBuyerStage(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
                                          @RequestBody BuyerStageRequest request) {
        return verification.decideBuyerStage(jwt, id, request);
    }

    @PatchMapping("/{kind}/{id}/documents/{documentId}")
    public SubjectDetail reviewDocument(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind, @PathVariable String id,
                                        @PathVariable UUID documentId, @RequestBody DocumentReviewRequest request) {
        return verification.reviewDocument(jwt, kind, id, documentId, request);
    }

    @GetMapping("/{kind}/{id}/documents/{documentId}/file")
    public ResponseEntity<Resource> document(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind,
                                             @PathVariable String id, @PathVariable UUID documentId) {
        return DocumentResponses.file(verification.download(jwt, kind, id, documentId));
    }

    /** Assigns a field inspection to a production area under review. */
    @PostMapping("/areas/{id}/inspection")
    public SubjectDetail requestInspection(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
                                           @RequestBody(required = false) ReasonRequest request) {
        return verification.requestInspection(jwt, id, request);
    }

    /** Records the result of the field inspection. */
    @PutMapping("/areas/{id}/inspection")
    public SubjectDetail recordInspection(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
                                          @RequestBody InspectionResultRequest request) {
        return verification.recordInspection(jwt, id, request);
    }

    @PostMapping("/{kind}/{id}/reverification")
    public SubjectDetail requestReverification(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind,
                                               @PathVariable String id, @RequestBody ReasonRequest request) {
        return verification.requestReverification(jwt, kind, id, request);
    }
}
