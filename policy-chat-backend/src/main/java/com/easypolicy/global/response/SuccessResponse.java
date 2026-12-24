package com.easypolicy.global.response;

/** 모든 성공 응답을 감싼다. */
public record SuccessResponse<T>(T data) {

    public static <T> SuccessResponse<T> of(T data) {
        return new SuccessResponse<>(data);
    }
}
