package com.easypolicy.post.code;

import com.easypolicy.global.error.code.ExceptionCode;
import org.springframework.http.HttpStatus;

public enum PostExceptionCode implements ExceptionCode {
    POST_NOT_FOUND(HttpStatus.NOT_FOUND, "게시글을 찾을 수 없습니다."),
    POST_UPDATE_FAILED(HttpStatus.NOT_FOUND, "수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다."),
    POST_FILE_DELETE_FAILED(HttpStatus.NOT_FOUND, "이미 삭제된 파일입니다."),
    POST_DELETE_FAILED(HttpStatus.NOT_FOUND, "이미 삭제된 게시글입니다."),
    POST_PUBLISHED_NOT_DELETABLE(HttpStatus.CONFLICT, "발행 중인 글은 삭제할 수 없습니다."),
    POST_INDEXING_IN_PROGRESS(HttpStatus.CONFLICT, "이 글을 발행하는 중입니다. 발행이 끝난 뒤 다시 시도해주세요."),
    POST_NOT_DRAFT(HttpStatus.CONFLICT, "작성 중인 게시글만 수정하거나 승인할 수 있습니다."),
    POST_EDIT_CONFLICT(HttpStatus.CONFLICT, "다른 곳에서 먼저 수정했습니다. 새로고침한 뒤 다시 저장해주세요."),
    POST_PARSING_IN_PROGRESS(HttpStatus.CONFLICT, "파일에서 텍스트를 추출하는 중입니다. 끝난 뒤 다시 시도해주세요."),
    POST_CONTENT_INCOMPLETE(HttpStatus.CONFLICT, "본문이 있는 청크가 없거나 본문이 비어 있는 청크가 있습니다."),
    POST_NOT_PUBLISHABLE(HttpStatus.CONFLICT, "승인했거나 보관한 게시글만 발행할 수 있습니다."),
    POST_FILE_NOT_FOUND(HttpStatus.NOT_FOUND, "파일을 찾을 수 없습니다."),
    POST_FILE_COUNT_EXCEEDED(HttpStatus.CONFLICT, "게시글에 올릴 수 있는 파일 수를 넘었습니다."),
    POST_FILE_IN_USE(HttpStatus.CONFLICT, "이 파일에서 만든 청크가 남아 있습니다. 청크를 먼저 삭제해주세요."),
    CHUNK_INVALID_TREE(HttpStatus.BAD_REQUEST, "청크의 상하 관계가 올바르지 않습니다."),
    CHUNK_INVALID_RELATION(HttpStatus.BAD_REQUEST, "연관 청크의 연결이 올바르지 않습니다."),
    CHUNK_INVALID_SOURCE(HttpStatus.BAD_REQUEST, "청크의 출처가 올바르지 않습니다."),
    CHUNK_NOT_IN_POST(HttpStatus.BAD_REQUEST, "이 게시글에 없는 청크가 포함되어 있습니다.");

    private final HttpStatus status;
    private final String message;

    PostExceptionCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    @Override
    public HttpStatus getStatus() {
        return status;
    }

    @Override
    public String getCode() {
        return name();
    }

    @Override
    public String getMessage() {
        return message;
    }
}
