package com.easypolicy.chat.service;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.ai.port.ChatModelException;
import com.easypolicy.ai.port.ChatPort;
import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.chat.code.ChatExceptionCode;
import com.easypolicy.chat.dto.AnswerStatus;
import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.chat.dto.ChatStage;
import com.easypolicy.chat.dto.ContextChunk;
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
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 질문 하나의 검색, 답변 생성, 검증. 대기열과 SSE는 맡지 않는다. */
@Service
@RequiredArgsConstructor
public class AnswerService {

    private static final int MAX_CONFIRMATION_CHOICES = 4;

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
        if (selected != null && selected.sourceOnly()) {
            // 확인에서 고른 청크는 검색과 모델 호출 없이 원문을 보인다
            return original(requestId, translated(
                    () -> retrievalService.findSelectedChunk(selected.postId(), selected.chunkId()))
                    .orElseThrow(() -> new ApplicationException(ChatExceptionCode.CHAT_SELECTION_EXPIRED)));
        }
        RetrievedContext context = translated(() -> retrieve(request));
        if (!hasEvidence(context, selected != null)) {
            return ChatAnswerResponse.noEvidence(requestId);
        }
        ChatCompletion completion = translated(
                () -> chatPort.generate(promptBuilder.build(request.question(), context.chunks())));
        progress.accept(ChatStage.VERIFYING);
        CitationValidator.Verdict verdict =
                citationValidator.validate(completion, context.chunks(), selected == null);
        // 용어는 기존 검사를 모두 통과한 답만 비교한다
        return verdict.status() == AnswerStatus.ANSWERED
                ? compared(requestId, request, context.chunks(), verdict)
                : respond(requestId, verdict);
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

    /**
     * 용어가 같으면 답하고, 다르거나 모델이 적은 대상이 원문에 없으면 모델의 답을 버린다(D-38). 처음 묻는 질문은 확인을
     * 돌려주고, 되묻기에서 고른 요청은 다시 확인하지 않고 고른 청크의 원문을 보인다.
     */
    private ChatAnswerResponse compared(String requestId, ChatQueryRequest request, List<ContextChunk> context,
            CitationValidator.Verdict verdict) {
        ChatQueryRequest.Selected selected = request.selected();
        ChunkDocument chosen = selected == null ? null : context.stream()
                .map(ContextChunk::chunk)
                .filter(chunk -> chunk.postId().equals(selected.postId())
                        && chunk.chunkId().equals(selected.chunkId()))
                .findFirst()
                .orElseThrow();
        Set<ChunkDocument> citedChunks = verdict.cited().stream()
                .map(CitationValidator.Cited::chunk)
                .collect(Collectors.toSet());
        // 선택지는 모델이 적은 순서가 아니라 근거를 준 순서다
        List<ChunkDocument> cited = context.stream()
                .map(ContextChunk::chunk)
                .filter(citedChunks::contains)
                .toList();
        TermComparator.Comparison comparison = TermComparator.compare(request.question(), verdict.questionTargets(),
                verdict.evidenceTargets(), cited, chosen);
        return switch (comparison.outcome()) {
            case SAME -> respond(requestId, verdict);
            case INVALID -> ChatAnswerResponse.noEvidence(requestId);
            case NOT_FOUND, DIFFERENT -> {
                if (chosen != null) {
                    yield original(requestId, chosen);
                }
                List<ChunkDocument> choices = cited.stream().limit(MAX_CONFIRMATION_CHOICES).toList();
                // 대상을 찾지 못하면 모델이 적은 말을 쓰지 않고 선택지 청크의 제목을 쓴다
                ChatAnswerResponse response = comparison.outcome() == TermComparator.Outcome.NOT_FOUND
                        ? ChatAnswerResponse.needsTargetConfirmation(requestId,
                                choices.stream().map(ChunkDocument::title).distinct().toList(),
                                ChoiceLabels.of(choices, true))
                        : ChatAnswerResponse.needsConfirmation(requestId, comparison.documentTerms(),
                                ChoiceLabels.of(choices, true));
                yield retrievalService.isStillValid(cited) ? response : ChatAnswerResponse.noEvidence(requestId);
            }
        };
    }

    /** 청크 원문을 고정 문구와 함께 보인다. PDF 청크는 본문 전체가 근거 하나다. */
    private ChatAnswerResponse original(String requestId, ChunkDocument chunk) {
        List<String> quotes = chunk.sourceAnchor().stream().anyMatch(anchor -> anchor.fileId() != null)
                ? List.of(chunk.content()) : List.of();
        Optional<List<ChatAnswerResponse.Citation>> citations =
                citations(List.of(new CitationValidator.Cited(PromptBuilder.sourceId(0), chunk, quotes)));
        if (citations.isEmpty() || !retrievalService.isStillValid(List.of(chunk))) {
            return ChatAnswerResponse.noEvidence(requestId);
        }
        return ChatAnswerResponse.original(requestId, citations.get().getFirst());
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
                response = ChatAnswerResponse.needsClarification(requestId, ChoiceLabels.of(used, false));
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
