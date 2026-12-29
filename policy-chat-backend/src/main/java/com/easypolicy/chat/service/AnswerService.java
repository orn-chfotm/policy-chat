package com.easypolicy.chat.service;

import com.easypolicy.ai.port.ChatPort;
import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.chat.dto.ChatStage;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.post.service.PostFileService;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 질문 하나의 검색, 답변 생성, 검증. 대기열과 SSE는 맡지 않는다. */
@Service
@RequiredArgsConstructor
public class AnswerService {

    private final RetrievalService retrievalService;
    private final PromptBuilder promptBuilder;
    private final ChatPort chatPort;
    private final CitationValidator citationValidator;
    private final PostFileService postFileService;
    private final ChatProperties properties;

    /**
     * 검증이 끝난 답변 하나. 스레드가 interrupt되면 모델 호출을 끊고 끝낸다.
     *
     * @param requestId 응답에 그대로 담는 요청 식별자
     * @param progress 단계가 바뀔 때 부른다
     * @return 근거 없음, 상충, 되묻기도 예외가 아니라 {@code status}로 돌려준다
     * @throws ApplicationException {@code CHAT_SELECTION_EXPIRED}: 고른 청크를 지금 답변에 쓸 수 없을 때.
     *                              {@code CHAT_TIMEOUT}: 모델 호출이 제한 시간을 넘겼을 때.
     *                              {@code CHAT_UNAVAILABLE}: ES나 Ollama에 연결할 수 없거나 5xx일 때
     */
    public ChatAnswerResponse answer(String requestId, ChatQueryRequest request, Consumer<ChatStage> progress) {
        throw new UnsupportedOperationException("답변 판정은 아직 구현하지 않았다");
    }

    /**
     * 고른 청크를 지금 답변에 쓸 수 있는지 확인한다. {@code selected}가 없으면 아무것도 하지 않는다. 스트림을 열기 전에
     * 부른다.
     *
     * @throws ApplicationException {@code CHAT_SELECTION_EXPIRED}: 청크가 없거나, 활성 글이 아니거나, 시행일 조건에 맞지
     *                              않을 때. {@code CHAT_UNAVAILABLE}: ES에 연결할 수 없거나 5xx일 때
     */
    public void requireSelectable(ChatQueryRequest request) {
        throw new UnsupportedOperationException("고른 청크 확인은 아직 구현하지 않았다");
    }
}
