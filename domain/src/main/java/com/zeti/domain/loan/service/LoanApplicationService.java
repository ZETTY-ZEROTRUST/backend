package com.zeti.domain.loan.service;

import com.zeti.domain.loan.model.entity.LoanApplication;

import java.util.List;
import java.util.UUID;

public interface LoanApplicationService {

    List<LoanApplication> listOwned(Long OwnerUserId);
    // 해당 사용자의 최근 신청서를 최대 20건 반환한다. 없으면 빈 리스트 반환.

    LoanApplication loadOwned(
            Long ownerUserId,
            UUID applicationPublicId
    );
    // 해당 소유자가 소유한 특정 신청서 한 건을 반환한다. 없으면 예외 처리.
}
