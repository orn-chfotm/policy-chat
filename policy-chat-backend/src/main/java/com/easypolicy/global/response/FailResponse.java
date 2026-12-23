package com.easypolicy.global.response;

import com.easypolicy.global.error.code.ExceptionCode;
import java.util.List;

/** 모든 실패 응답의 형식. */
public record FailResponse(String code, String message, List<Detail> details) {

    public FailResponse {
        details = List.copyOf(details);
    }

    public static FailResponse of(ExceptionCode code) {
        return new FailResponse(code.getCode(), code.getMessage(), List.of());
    }

    public record Detail(String field, String reason) {
    }
}
