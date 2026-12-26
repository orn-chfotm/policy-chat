package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.indexing.domain.IndexCleanup;
import com.easypolicy.indexing.repository.IndexCleanupRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 정리 기록을 읽은 뒤 그 행이 사라진 상태에서 멱등 삭제가 예외 없이 0건으로 끝나야 한다. 한 트랜잭션 안에서 기록을 읽고
 * 같은 커넥션의 JDBC로 행을 지워 "읽은 뒤 행이 사라진" 상태를 결정적으로 재현한다. 실제 두 트랜잭션의 경합은 검증하지 않는다.
 */
class IndexCleanupConcurrentDeleteTest extends IndexingWorkerTestSupport {

    @Autowired
    private IndexCleanupRepository indexCleanupRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void deletesNothingWithoutErrorWhenOtherTransactionDeletedFirst() throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        insertCleanup(boardId, postId, -1);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        // 이 트랜잭션이 기록을 읽은 뒤, 같은 커넥션의 JDBC로 행을 지워 읽은 뒤 행이 사라진 상태를 만든다
        Integer deleted = tx.execute(status -> {
            IndexCleanup loaded = indexCleanupRepository.findById(postId).orElseThrow();
            assertThat(loaded).isNotNull();
            jdbc.update("delete from index_cleanups where post_id = ?", postId);
            return indexCleanupRepository.deleteByPostId(postId);
        });

        assertThat(deleted).isZero();
        assertThat(countCleanups(postId)).isZero();
    }

    @Test
    void deletesExistingRecordAndReportsOne() throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        insertCleanup(boardId, postId, -1);

        Integer deleted = new TransactionTemplate(transactionManager)
                .execute(status -> indexCleanupRepository.deleteByPostId(postId));

        assertThat(deleted).isEqualTo(1);
        assertThat(countCleanups(postId)).isZero();
    }
}
