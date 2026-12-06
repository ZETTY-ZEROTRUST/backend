package com.zeti.domain.shared.error.exception;

import com.zeti.domain.shared.error.ApiException;
import com.zeti.domain.shared.error.ErrorCode;

public class ResourceNotFoundException extends ApiException{

    public ResourceNotFoundException (String message) {
        super(ErrorCode.NOT_FOUND, message);
    }
}
