package com.zeti.infrastructure.loan.persistence;

import com.zeti.domain.loan.model.entity.LoanApplication;
import com.zeti.domain.loan.repository.LoanApplicationRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LoanApplicationJpaRepository
        extends JpaRepository<LoanApplication, Long>,
                LoanApplicationRepository {
}

