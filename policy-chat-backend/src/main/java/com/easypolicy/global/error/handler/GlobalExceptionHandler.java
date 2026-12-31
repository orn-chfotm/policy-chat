package com.easypolicy.global.error.handler;

import com.easypolicy.global.error.code.ExceptionCode;
import com.easypolicy.global.error.code.SystemExceptionCode;
import com.easypolicy.global.error.exception.BaseException;
import com.easypolicy.global.response.FailResponse;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String TYPE_MISMATCH_REASON = "형식이 올바르지 않습니다.";

    @ExceptionHandler(BaseException.class)
    public ResponseEntity<FailResponse> handleBase(BaseException e) {
        return respond(e.getExceptionCode(), List.of(), e);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<FailResponse> handleBind(BindException e) {
        List<FailResponse.Detail> details = e.getFieldErrors().stream()
                .map(error -> new FailResponse.Detail(error.getField(),
                        error.isBindingFailure() ? TYPE_MISMATCH_REASON : error.getDefaultMessage()))
                .toList();
        return respond(SystemExceptionCode.INVALID_INPUT, details, e);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<FailResponse> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return respond(SystemExceptionCode.INVALID_INPUT,
                List.of(new FailResponse.Detail(e.getName(), TYPE_MISMATCH_REASON)), e);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<FailResponse> handleNotReadable(HttpMessageNotReadableException e) {
        return respond(SystemExceptionCode.INVALID_INPUT, List.of(), e);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<FailResponse> handleUploadSize(MaxUploadSizeExceededException e) {
        return respond(SystemExceptionCode.FILE_SIZE_EXCEEDED, List.of(), e);
    }

    /** 클라이언트가 끊은 비동기 연결의 알림이다. 응답을 보낼 곳이 없고 서버 오류도 아니라 아무것도 하지 않는다. */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleDisconnected() {
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<FailResponse> handleOther(Exception e) {
        return respond(e instanceof ErrorResponse response ? toCode(response) : SystemExceptionCode.INTERNAL_ERROR,
                List.of(), e);
    }

    private SystemExceptionCode toCode(ErrorResponse response) {
        return switch (response.getStatusCode().value()) {
            case 404 -> SystemExceptionCode.RESOURCE_NOT_FOUND;
            case 405 -> SystemExceptionCode.METHOD_NOT_ALLOWED;
            case 415 -> SystemExceptionCode.UNSUPPORTED_MEDIA_TYPE;
            default -> response.getStatusCode().is4xxClientError()
                    ? SystemExceptionCode.INVALID_INPUT
                    : SystemExceptionCode.INTERNAL_ERROR;
        };
    }

    // 4xx는 예외 message를 남기지 않는다. 요청 본문(규정 내용)이 들어 있을 수 있다
    private ResponseEntity<FailResponse> respond(ExceptionCode code, List<FailResponse.Detail> details, Exception e) {
        if (code.getStatus().is5xxServerError() && !code.isRoutineRejection()) {
            log.error("request failed: {}", code.getCode(), e);
        } else if (code.getStatus() == HttpStatus.NOT_FOUND) {
            log.info("request rejected: {}", code.getCode());
        } else {
            log.warn("request rejected: {} ({})", code.getCode(), e.getClass().getSimpleName());
        }
        // Accept가 text/event-stream뿐인 요청도 실패는 JSON으로 받는다
        return ResponseEntity.status(code.getStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(new FailResponse(code.getCode(), code.getMessage(), details));
    }
}
