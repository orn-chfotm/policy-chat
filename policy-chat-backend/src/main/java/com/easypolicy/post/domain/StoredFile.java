package com.easypolicy.post.domain;

/** 저장소에 넣은 원본 파일의 정보. */
public record StoredFile(String storageKey, String originalName, String mime, String sha256) {
}
