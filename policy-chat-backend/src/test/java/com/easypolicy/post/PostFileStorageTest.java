package com.easypolicy.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.easypolicy.post.service.PostFileStorage;
import com.easypolicy.post.service.StorageProperties;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

/** 원본 파일 저장이 실패했을 때의 예외와 로그. */
class PostFileStorageTest {

    private final Logger logger = (Logger) LoggerFactory.getLogger(PostFileStorage.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @TempDir
    private Path root;

    @BeforeEach
    void captureLogs() {
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        logger.detachAppender(logs);
    }

    @Test
    void keepsStoreFailureAndWarnsWhenCleanupAlsoFails() {
        IOException storeFailure = new IOException("저장 실패 원인");
        List<String> deletedKeys = new ArrayList<>();
        PostFileStorage storage = new PostFileStorage(new StorageProperties(root, 10)) {
            @Override
            public void delete(String storageKey) {
                deletedKeys.add(storageKey);
                throw new UncheckedIOException(new IOException("정리 실패 원인"));
            }
        };

        Throwable thrown = catchThrowable(() -> storage.store(failingStream(storeFailure), "a.pdf",
                "application/pdf"));

        assertThat(thrown).isInstanceOf(UncheckedIOException.class);
        assertThat(thrown.getCause()).isSameAs(storeFailure);
        assertThat(deletedKeys).hasSize(1);
        assertThat(warnings()).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage())
                    .isEqualTo("원본 파일을 지우지 못했습니다. storageKey=" + deletedKeys.getFirst());
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void leavesNoFileAndNoWarningWhenCleanupSucceeds() {
        IOException storeFailure = new IOException("저장 실패 원인");
        PostFileStorage storage = new PostFileStorage(new StorageProperties(root, 10));

        Throwable thrown = catchThrowable(() -> storage.store(failingStream(storeFailure), "a.pdf",
                "application/pdf"));

        assertThat(thrown).isInstanceOf(UncheckedIOException.class);
        assertThat(thrown.getCause()).isSameAs(storeFailure);
        assertThat(root).isEmptyDirectory();
        assertThat(warnings()).isEmpty();
    }

    private List<ILoggingEvent> warnings() {
        return logs.list.stream().filter(event -> event.getLevel() == Level.WARN).toList();
    }

    /** 조금 읽힌 뒤 실패해 저장하다 만 파일이 생기는 입력. */
    private static InputStream failingStream(IOException failure) {
        return new InputStream() {
            private boolean started;

            @Override
            public int read() throws IOException {
                if (started) {
                    throw failure;
                }
                started = true;
                return '%';
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                buffer[offset] = (byte) read();
                return 1;
            }
        };
    }
}
