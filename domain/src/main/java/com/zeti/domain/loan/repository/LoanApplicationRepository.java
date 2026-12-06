package com.zeti.domain.loan.repository;

import com.zeti.domain.loan.model.entity.LoanApplication;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoanApplicationRepository {

    List<LoanApplication> findTop20ByOwnerUserIdOrderBySubmittedAtDescIdDesc(
            Long ownerUserId
    );

    Optional<LoanApplication> findByApplicationPublicIdAndOwnerUserId(
            UUID applicationPublicId,
            Long ownerUserId
    );
}
