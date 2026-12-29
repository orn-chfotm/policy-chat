package com.easypolicy.post.service;

import com.easypolicy.post.domain.StoredFile;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/** 원본 파일을 디스크에 보관한다. 저장한 파일은 고치지 않는다. */
@Component
@EnableConfigurationProperties(StorageProperties.class)
public class PostFileStorage {

    private static final Logger log = LoggerFactory.getLogger(PostFileStorage.class);

    private final Path root;

    public PostFileStorage(StorageProperties properties) {
        this.root = properties.path().toAbsolutePath().normalize();
    }

    /** 새 이름으로 저장하고 SHA-256을 계산한다. 올린 파일 이름은 경로에 쓰지 않는다. */
    public StoredFile store(InputStream input, String originalName, String mime) {
        String storageKey = UUID.randomUUID().toString();
        MessageDigest digest = sha256();
        try {
            Files.createDirectories(root);
            Files.copy(new DigestInputStream(input, digest), resolve(storageKey));
        } catch (IOException e) {
            // 정리의 실패가 저장의 원래 예외를 가리지 않게 여기서 잡는다. PostFileCleaner가 이 클래스를 주입받으므로 여기서 쓰면 순환한다
            try {
                delete(storageKey);
            } catch (RuntimeException cleanupFailure) {
                log.warn("원본 파일을 지우지 못했습니다. storageKey={}", storageKey);
            }
            throw new UncheckedIOException(e);
        }
        return new StoredFile(storageKey, originalName, mime, HexFormat.of().formatHex(digest.digest()));
    }

    public Path resolve(String storageKey) {
        return root.resolve(storageKey);
    }

    /** 게시글에 등록하지 못했거나 어느 게시글도 쓰지 않는 파일을 지운다. */
    public void delete(String storageKey) {
        try {
            Files.deleteIfExists(resolve(storageKey));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
