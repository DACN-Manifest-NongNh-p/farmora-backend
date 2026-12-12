package com.agrisupply.platform.service;

import java.util.List;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.agrisupply.platform.domain.VerificationTypes.Status;
import com.agrisupply.platform.dto.UserDtos.UserView;
import com.agrisupply.platform.dto.VerificationDtos.SupplierSubmission;
import com.agrisupply.platform.exception.ValidationFailedException;
import com.agrisupply.platform.repository.ProductionAreaRepository;
import com.agrisupply.platform.repository.ProductionAreaRepository.AreaRow;
import com.agrisupply.platform.repository.SupplierRepository;

/**
 * One submission for the supplier: the identity and every production area still to send go to the coordinator
 * together, or none of them does. The first submission carries the identity and at least one area.
 */
@Service
public class SupplierSubmissionService {

    private final UserService users;
    private final SupplierRepository suppliers;
    private final ProductionAreaRepository areaRows;
    private final SupplierVerificationService identity;
    private final ProductionAreaService areas;

    public SupplierSubmissionService(UserService users, SupplierRepository suppliers, ProductionAreaRepository areaRows,
                                     SupplierVerificationService identity, ProductionAreaService areas) {
        this.users = users;
        this.suppliers = suppliers;
        this.areaRows = areaRows;
        this.identity = identity;
        this.areas = areas;
    }

    @Transactional
    public SupplierSubmission submit(Jwt jwt) {
        UserView me = users.sync(jwt);
        Status status = suppliers.find(me.id()).map(s -> VerificationWorkflow.status(s.review())).orElse(Status.NOT_SUBMITTED);
        boolean sendIdentity = status == Status.NOT_SUBMITTED || status == Status.NEEDS_ADDITIONAL_INFORMATION
                || status == Status.REJECTED;
        List<AreaRow> toSend = areaRows.bySupplier(me.id()).stream().filter(areas::submittable).toList();
        if (status == Status.NOT_SUBMITTED && toSend.isEmpty()) {
            throw VerificationWorkflow.conflict("Declare at least one production area before submitting");
        }
        if (!sendIdentity && toSend.isEmpty()) {
            throw VerificationWorkflow.conflict("Nothing to submit");
        }
        if (sendIdentity) {
            identity.submit(jwt);
        }
        for (AreaRow area : toSend) {
            try {
                areas.submit(jwt, area.id());
            } catch (ValidationFailedException e) {
                throw new ValidationFailedException(area.areaCode() + " · " + area.areaName() + ": " + e.getMessage(), e.getErrors());
            }
        }
        return new SupplierSubmission(identity.profile(jwt), areas.list(jwt));
    }
}
