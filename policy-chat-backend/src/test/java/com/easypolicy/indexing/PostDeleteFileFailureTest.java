package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.post.service.PostFileStorage;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** 커밋 뒤 파일 삭제가 실패해도 DB 삭제와 응답은 유지된다(B-9, file-delete-after-commit). */
class PostDeleteFileFailureTest extends PostDeleteTestSupport {

    @MockitoSpyBean
    private PostFileStorage storageSpy;

    private void failEveryFileDeletion() {
        doThrow(new UncheckedIOException(new IOException("삭제 실패"))).when(storageSpy).delete(any());
    }

    @Test
    void postDeleteStaysCommittedAndTriesRemainingFilesWhenStorageFails() throws Exception {
        long postId = richPost(createBoard(), false);
        attachFile(postId);
        failEveryFileDeletion();

        deletePost(postId).andExpect(status().isNoContent());

        assertThat(rowsOf(postId)).isEqualTo(noRows());
        getJson("/api/posts/{id}", postId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
        // 첫 파일이 실패해도 다음 파일을 계속 지운다
        verify(storageSpy, times(2)).delete(any());
    }

    @Test
    void fileDeleteApiReturnsNoContentWhenStorageFails() throws Exception {
        long postId = createPostIn(createBoard());
        long fileId = attachFile(postId);
        insertParseJob(postId, fileId, "SUCCEEDED");
        failEveryFileDeletion();

        deletePath("/api/posts/{postId}/files/{fileId}", postId, fileId).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("select count(*) from post_files where file_id = ?", Integer.class, fileId))
                .isZero();
        verify(storageSpy).delete(any());
    }

    @Test
    void uploadCleanupFailureKeepsOriginalError() throws Exception {
        failEveryFileDeletion();

        // 없는 글에 올리면 등록이 실패해 저장한 파일을 지우려 하지만 그것도 실패한다. 응답은 원래 오류다
        upload(0, "%PDF-test".getBytes()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));

        verify(storageSpy).delete(any());
    }
}
