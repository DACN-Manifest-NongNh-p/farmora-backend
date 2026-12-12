package com.agrisupply.platform.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.agrisupply.platform.domain.VerificationTypes.Status;
import com.agrisupply.platform.dto.UserDtos.UserView;
import com.agrisupply.platform.dto.VerificationDtos.Blocker;
import com.agrisupply.platform.dto.VerificationDtos.BuyerProgress;
import com.agrisupply.platform.dto.VerificationDtos.SupplierProgress;
import com.agrisupply.platform.dto.VerificationDtos.VerificationSummary;
import com.agrisupply.platform.repository.BuyerRepository;
import com.agrisupply.platform.repository.BuyerRepository.BuyerRow;
import com.agrisupply.platform.repository.ProductionAreaRepository;
import com.agrisupply.platform.repository.ProductionAreaRepository.AreaRow;
import com.agrisupply.platform.repository.SupplierRepository;

/**
 * What an account may do given its verification (SRD01-F07). The summary drives the frontend's reminders and
 * progress; the require* methods are for the supply and commitment flows (B1–B3).
 */
@Service
public class VerificationGateService {

    private final UserService users;
    private final SupplierRepository suppliers;
    private final ProductionAreaRepository areas;
    private final BuyerRepository buyers;
    private final VerificationViews views;
    private final boolean requireVerifiedEmail;

    public VerificationGateService(UserService users, SupplierRepository suppliers, ProductionAreaRepository areas,
                                   BuyerRepository buyers, VerificationViews views,
                                   @Value("${app.verification.require-verified-email:false}") boolean requireVerifiedEmail) {
        this.users = users;
        this.suppliers = suppliers;
        this.areas = areas;
        this.buyers = buyers;
        this.views = views;
        this.requireVerifiedEmail = requireVerifiedEmail;
    }

    @Transactional
    public VerificationSummary summary(Jwt jwt) {
        UserView me = users.sync(jwt);
        List<Blocker> blockers = new ArrayList<>();
        if (requireVerifiedEmail && !me.emailVerified()) {
            blockers.add(new Blocker("EMAIL_NOT_VERIFIED", "Verify your email address before submitting your profile", "account"));
        }
        if (me.roles().contains("SUPPLIER")) {
            String identity = suppliers.find(me.id()).map(s -> s.review().status()).orElse(Status.NOT_SUBMITTED.name());
            List<AreaRow> own = areas.bySupplier(me.id());
            int verifiedAreas = (int) own.stream().filter(a -> Status.VERIFIED.name().equals(a.review().status())).count();
            boolean identityVerified = Status.VERIFIED.name().equals(identity);
            if (!identityVerified) {
                blockers.add(new Blocker("IDENTITY_NOT_VERIFIED", identityMessage(identity), "supplier-profile"));
            } else if (own.isEmpty()) {
                blockers.add(new Blocker("NO_PRODUCTION_AREA", "Declare a production area", "production-areas"));
            } else if (verifiedAreas == 0) {
                blockers.add(new Blocker("NO_VERIFIED_AREA", "Wait until one of your production areas is verified", "production-areas"));
            }
            return new VerificationSummary("SUPPLIER", me.emailVerified(), requireVerifiedEmail,
                    new SupplierProgress(identity, own.size(), verifiedAreas), null,
                    identityVerified && verifiedAreas > 0, false, blockers);
        }
        if (me.roles().contains("BUYER")) {
            BuyerRow buyer = buyers.find(me.id()).orElse(null);
            String status = buyer == null ? Status.NOT_SUBMITTED.name() : buyer.review().status();
            boolean verified = Status.VERIFIED.name().equals(status);
            if (!verified) {
                blockers.add(new Blocker("BUYER_NOT_VERIFIED", identityMessage(status), "buyer-profile"));
            }
            return new VerificationSummary("BUYER", me.emailVerified(), requireVerifiedEmail, null,
                    new BuyerProgress(status, buyer == null ? null : views.currentStage(buyer)), false, verified, blockers);
        }
        String role = me.roles().isEmpty() ? null : me.roles().get(0);
        return new VerificationSummary(role, me.emailVerified(), requireVerifiedEmail, null, null, false, false, blockers);
    }

    /** For the supply flows: the supplier is verified and the area is theirs and VERIFIED (SRD01-FR-41, FR-42). */
    @Transactional(readOnly = true)
    public void requireVerifiedArea(String supplierId, UUID areaId) {
        boolean identity = suppliers.find(supplierId).map(s -> Status.VERIFIED.name().equals(s.review().status())).orElse(false);
        if (!identity) {
            throw VerificationWorkflow.conflict("Your supplier identity must be verified first");
        }
        boolean area = areas.find(areaId)
                .filter(a -> a.supplierId().equals(supplierId))
                .map(a -> Status.VERIFIED.name().equals(a.review().status())).orElse(false);
        if (!area) {
            throw VerificationWorkflow.conflict("Choose a verified production area of yours as the origin");
        }
    }

    /** For the commitment flows: the buyer profile is VERIFIED (SRD01-FR-43). */
    @Transactional(readOnly = true)
    public void requireVerifiedBuyer(String buyerId) {
        boolean verified = buyers.find(buyerId).map(b -> Status.VERIFIED.name().equals(b.review().status())).orElse(false);
        if (!verified) {
            throw VerificationWorkflow.conflict("Your buyer profile must be verified first");
        }
    }

    private static String identityMessage(String status) {
        return switch (Status.valueOf(status)) {
            case NOT_SUBMITTED -> "Complete and submit your verification profile";
            case PENDING_VERIFICATION, UNDER_REVIEW -> "Your profile is being verified";
            case NEEDS_ADDITIONAL_INFORMATION -> "A coordinator asked for more information";
            case REJECTED -> "Your profile was rejected; review the reason and submit again";
            case VERIFIED -> "Verified";
        };
    }
}
