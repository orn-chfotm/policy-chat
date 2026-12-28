package com.easypolicy.chat.service;

import com.easypolicy.ai.port.EmbeddingPort;
import com.easypolicy.board.service.BoardService;
import com.easypolicy.chat.dto.RetrievedContext;
import com.easypolicy.search.port.SearchPort;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 질문 하나의 근거를 발행 중인 글에서 찾는다. 트랜잭션을 열지 않는다. */
@Service
@RequiredArgsConstructor
public class RetrievalService {

    private final BoardService boardService;
    private final EmbeddingPort embeddingPort;
    private final SearchPort searchPort;
    private final ContextBuilder contextBuilder;
    private final Clock clock;

    /**
     * 활성 글이 없으면 임베딩과 검색을 하지 않고 빈 결과다.
     *
     * @throws com.easypolicy.ai.port.EmbeddingException 질문 임베딩에 실패했을 때
     * @throws com.easypolicy.search.port.SearchException 검색에 실패했을 때
     */
    public RetrievedContext retrieve(String question) {
        return new RetrievedContext(List.of(), null);
    }
}
