package com.easypolicy.chat.service;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.ai.port.ChatModelException;
import com.easypolicy.ai.port.ChatPort;
import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.chat.code.ChatExceptionCode;
import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.chat.dto.ChatStage;
import com.easypolicy.chat.dto.RetrievedContext;
import com.easypolicy.global.error.code.SystemExceptionCode;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.post.dto.PostFileResponse;
import com.easypolicy.post.service.PostFileService;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.SearchException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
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
     * @throws ChatModelException 사유가 {@code CANCELLED}일 때만 그대로 던진다
     */
    public ChatAnswerResponse answer(String requestId, ChatQueryRequest request, Consumer<ChatStage> progress) {
        progress.accept(ChatStage.GENERATING);
        ChatQueryRequest.Selected selected = request.selected();
        RetrievedContext context = translated(() -> retrieve(request));
        if (!hasEvidence(context, selected != null)) {
            return ChatAnswerResponse.noEvidence(requestId);
        }
        ChatCompletion completion = translated(
                () -> chatPort.generate(promptBuilder.build(request.question(), context.chunks())));
        progress.accept(ChatStage.VERIFYING);
        CitationValidator.Verdict verdict =
                citationValidator.validate(completion, context.chunks(), selected == null);
        return respond(requestId, verdict);
    }

    /**
     * 고른 청크를 지금 답변에 쓸 수 있는지 확인한다. {@code selected}가 없으면 아무것도 하지 않는다. 스트림을 열기 전에
     * 부른다.
     *
     * @throws ApplicationException {@code CHAT_SELECTION_EXPIRED}: 청크가 없거나, 활성 글이 아니거나, 시행일 조건에 맞지
     *                              않을 때. {@code CHAT_UNAVAILABLE}: ES에 연결할 수 없거나 5xx일 때
     */
    public void requireSelectable(ChatQueryRequest request) {
        ChatQueryRequest.Selected selected = request.selected();
        if (selected != null
                && !translated(() -> retrievalService.isSelectable(selected.postId(), selected.chunkId()))) {
            throw new ApplicationException(ChatExceptionCode.CHAT_SELECTION_EXPIRED);
        }
    }

    private RetrievedContext retrieve(ChatQueryRequest request) {
        ChatQueryRequest.Selected selected = request.selected();
        if (selected == null) {
            return retrievalService.retrieve(request.question());
        }
        return retrievalService.retrieveSelected(selected.postId(), selected.chunkId())
                .orElseThrow(() -> new ApplicationException(ChatExceptionCode.CHAT_SELECTION_EXPIRED));
    }

    // 모델을 부르기 전의 판정. 고른 청크에는 점수 하한을 적용하지 않는다
    private boolean hasEvidence(RetrievedContext context, boolean selected) {
        if (context.chunks().isEmpty() || context.essentialDropped()) {
            return false;
        }
        Double score = context.topVectorScore();
        return selected || context.clauseMatched() || score != null && score >= properties.minVectorScore();
    }

    /** 응답을 만든 뒤, 담은 출처가 그 사이에도 유효한지 확인한다. */
    private ChatAnswerResponse respond(String requestId, CitationValidator.Verdict verdict) {
        ChatAnswerResponse response;
        List<ChunkDocument> used;
        switch (verdict.status()) {
            case ANSWERED, CONFLICT -> {
                used = verdict.cited().stream().map(CitationValidator.Cited::chunk).toList();
                Optional<List<ChatAnswerResponse.Citation>> citations = citations(verdict.cited());
                if (citations.isEmpty()) {
                    return ChatAnswerResponse.noEvidence(requestId);
                }
                response = verdict.answer() == null
                        ? ChatAnswerResponse.conflict(requestId, citations.get())
                        : ChatAnswerResponse.answered(requestId, verdict.answer(), citations.get());
            }
            case NEEDS_CLARIFICATION -> {
                used = verdict.candidates();
                response = ChatAnswerResponse.needsClarification(requestId, ChoiceLabels.of(used));
            }
            default -> {
                return ChatAnswerResponse.noEvidence(requestId);
            }
        }
        return retrievalService.isStillValid(used) ? response : ChatAnswerResponse.noEvidence(requestId);
    }

    /** PDF 파일 이름을 하나라도 찾지 못하면 출처를 보일 수 없어 빈 값이다. */
    private Optional<List<ChatAnswerResponse.Citation>> citations(List<CitationValidator.Cited> cited) {
        Map<Long, Map<Long, String>> fileNames = new HashMap<>();
        List<ChatAnswerResponse.Citation> citations = new ArrayList<>();
        for (CitationValidator.Cited source : cited) {
            ChunkDocument chunk = source.chunk();
            // 파일이 있는 앵커만 PDF다. 없으면 직접 작성한 청크다
            List<ChunkDocument.SourceAnchor> anchors = chunk.sourceAnchor().stream()
                    .filter(anchor -> anchor.fileId() != null)
                    .toList();
            List<ChatAnswerResponse.SourceFile> files = new ArrayList<>();
            for (ChunkDocument.SourceAnchor anchor : anchors) {
                String name = fileNames.computeIfAbsent(chunk.postId(), this::fileNames).get(anchor.fileId());
                if (name == null) {
                    return Optional.empty();
                }
                files.add(new ChatAnswerResponse.SourceFile(anchor.fileId(), name, anchor.pageStart(),
                        anchor.pageEnd()));
            }
            citations.add(new ChatAnswerResponse.Citation(source.sourceId(), chunk.postId(), chunk.chunkId(),
                    chunk.title(), chunk.categoryPath(), chunk.clauseNo(), chunk.effectiveFrom(), source.quotes(),
                    files, anchors.isEmpty() ? chunk.content() : null));
        }
        return Optional.of(citations);
    }

    private Map<Long, String> fileNames(Long postId) {
        return postFileService.getAll(postId).stream()
                .collect(Collectors.toMap(PostFileResponse::id, PostFileResponse::originalName));
    }

    // 하위 포트의 예외 message에는 입력과 응답 본문이 없어 cause로 붙인다
    private static <T> T translated(Supplier<T> call) {
        try {
            return call.get();
        } catch (EmbeddingException e) {
            throw new ApplicationException(switch (e.getReason()) {
                case TIMEOUT -> ChatExceptionCode.CHAT_TIMEOUT;
                case UNAVAILABLE -> ChatExceptionCode.CHAT_UNAVAILABLE;
                case INPUT_TOO_LONG, INVALID -> SystemExceptionCode.INTERNAL_ERROR;
            }, e);
        } catch (SearchException e) {
            throw new ApplicationException(e.getReason() == SearchException.Reason.UNAVAILABLE
                    ? ChatExceptionCode.CHAT_UNAVAILABLE : SystemExceptionCode.INTERNAL_ERROR, e);
        } catch (ChatModelException e) {
            throw new ApplicationException(switch (e.getReason()) {
                case TIMEOUT -> ChatExceptionCode.CHAT_TIMEOUT;
                case UNAVAILABLE -> ChatExceptionCode.CHAT_UNAVAILABLE;
                case INVALID -> SystemExceptionCode.INTERNAL_ERROR;
                case CANCELLED -> throw e;
            }, e);
        }
    }
}
