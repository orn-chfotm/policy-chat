package com.easypolicy.indexing.service;

import com.easypolicy.indexing.dto.IndexingJobResponse;
import java.util.List;
import org.springframework.stereotype.Service;

/** 발행 요청과 색인 작업의 조회·재시도. 테스트 검토용 골격이며 아직 구현하지 않았다. */
@Service
public class IndexingService {

    /** 게시글의 전체 색인 작업을 만든다. 같은 글과 같은 키의 작업이 있으면 그 작업을 돌려준다. */
    public IndexingJobResponse publish(Long postId, String idempotencyKey) {
        throw new UnsupportedOperationException("구현 전");
    }

    /** 색인 작업 하나를 조회한다. */
    public IndexingJobResponse get(Long jobId) {
        throw new UnsupportedOperationException("구현 전");
    }

    /** 게시글의 색인 작업을 최근 것부터 조회한다. */
    public List<IndexingJobResponse> getAll(Long postId) {
        throw new UnsupportedOperationException("구현 전");
    }

    /** 실패한 색인 작업을 다시 대기시킨다. */
    public IndexingJobResponse retry(Long jobId) {
        throw new UnsupportedOperationException("구현 전");
    }
}
