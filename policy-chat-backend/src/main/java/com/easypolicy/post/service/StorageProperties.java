package com.easypolicy.post.service;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 원본 파일 저장 설정.
 *
 * @param path 파일을 두는 폴더. 상대 경로면 실행 위치를 기준으로 한다
 * @param maxFilesPerPost 게시글 하나에 등록할 수 있는 파일 수
 */
@ConfigurationProperties("easy-policy.storage")
public record StorageProperties(Path path, int maxFilesPerPost) {
}
