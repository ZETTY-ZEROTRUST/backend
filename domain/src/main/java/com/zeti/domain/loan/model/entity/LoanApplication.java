package com.zeti.domain.loan.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "loan_applications")
public class LoanApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "application_public_id", nullable = false, updatable = false, unique = true)
    private UUID applicationPublicId;

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    @Column(name = "application_status", nullable = false, length = 30)
    private String applicationStatus;

    @Column(name = "annual_income", nullable = false)
    private long annualIncome;
    // 반드시 값이 있으므로 long.

    @Column(name = "existing_loan_balance", nullable = false)
    private long existingLoanBalance;

    @Column(name = "requested_amount", nullable = false)
    private long requestedAmount;

    @Column(name = "estimated_limit")
    private Long estimatedLimit;
    // 미산출 상태인 null을 표현해야 하므로 Long.

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LoanApplication() {
    }

    public Long getId() {
        return id;
    }

    public UUID getApplicationPublicId() {
        return applicationPublicId;
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public String getApplicationStatus() {
        return applicationStatus;
    }

    public long getAnnualIncome() {
        return annualIncome;
    }

    public long getExistingLoanBalance() {
        return existingLoanBalance;
    }

    public long getRequestedAmount() {
        return requestedAmount;
    }

    public Long getEstimatedLimit() {
        return estimatedLimit;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
