package com.easypolicy.post.service;

import java.util.Collection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * DB 반영이 끝난 뒤 저장소의 원본 파일을 지운다. 트랜잭션 안에서 부르지 않는다. 지우지 못해도 호출한 API의 결과는
 * 바꾸지 않는다.
 */
@Component
public class PostFileCleaner {

    private static final Logger log = LoggerFactory.getLogger(PostFileCleaner.class);

    private final PostFileStorage postFileStorage;

    public PostFileCleaner(PostFileStorage postFileStorage) {
        this.postFileStorage = postFileStorage;
    }

    /**
     * 파일을 하나씩 지운다. 하나가 실패하면 {@code storage_key}만 WARN으로 남기고 다음 파일을 계속 지운다. 오류를
     * 던지지 않는다.
     */
    public void deleteAll(Collection<String> storageKeys) {
        for (String storageKey : storageKeys) {
            try {
                postFileStorage.delete(storageKey);
            } catch (RuntimeException e) {
                log.warn("원본 파일을 지우지 못했습니다. storageKey={}", storageKey);
            }
        }
    }
}
