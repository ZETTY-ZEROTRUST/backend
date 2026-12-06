package com.zeti.application.loan;

import com.zeti.domain.loan.model.entity.LoanApplication;
import com.zeti.domain.loan.repository.LoanApplicationRepository;
import com.zeti.domain.loan.service.LoanApplicationService;
import com.zeti.domain.shared.error.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class LoanApplicationServiceImpl
        implements LoanApplicationService{

    private final LoanApplicationRepository loanApplicationRepository;

    public LoanApplicationServiceImpl(
            LoanApplicationRepository loanApplicationRepository
    ) {
        this.loanApplicationRepository = loanApplicationRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LoanApplication> listOwned(Long ownerUserId) {
        Objects.requireNonNull(ownerUserId, "ownerUserId is required");

        return loanApplicationRepository
                .findTop20ByOwnerUserIdOrderBySubmittedAtDescIdDesc(
                        ownerUserId
                );
    }

    @Override
    @Transactional(readOnly = true)
    public LoanApplication loadOwned(
            Long ownerUserId,
            UUID applicationPublicId
    ) {
        Objects.requireNonNull(ownerUserId, "ownerUserId is required");
        Objects.requireNonNull(
                applicationPublicId,
                "applicationPublicId is required"
        );

        return loanApplicationRepository
                .findByApplicationPublicIdAndOwnerUserId(
                        applicationPublicId,
                        ownerUserId
                ).orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Loan application not found"
                        )

        );
    }
}
