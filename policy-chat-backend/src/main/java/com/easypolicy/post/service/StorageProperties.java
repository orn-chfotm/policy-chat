package com.easypolicy.post.service;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 원본 파일 저장 설정. 값이 없거나 잘못되면 시작에 실패한다.
 *
 * @param path 파일을 두는 폴더. 상대 경로면 실행 위치를 기준으로 한다
 * @param maxFilesPerPost 게시글 하나에 등록할 수 있는 파일 수
 */
@Validated
@ConfigurationProperties("easy-policy.storage")
public record StorageProperties(@NotNull Path path, @Positive int maxFilesPerPost) {
}
