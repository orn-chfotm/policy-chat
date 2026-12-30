package com.easypolicy.chat.service;

import static com.easypolicy.search.SearchFixtures.chunk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.ai.port.ChatPort;
import com.easypolicy.chat.dto.AnswerStatus;
import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.chat.dto.ChatStage;
import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.chat.dto.RetrievedContext;
import com.easypolicy.post.dto.PostFileResponse;
import com.easypolicy.post.service.PostFileService;
import com.easypolicy.search.port.ChunkDocument;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import tools.jackson.databind.json.JsonMapper;

/** 검색, 모델, 파일 조회를 대역으로 바꾼 답변 테스트의 공통 준비. 근거는 지어낸 내용이다. */
abstract class AnswerTestSupport {

    static final String REQUEST_ID = "req-1";
    static final String QUESTION = "보관함은 언제까지 신청하나요?";
    static final String CONTENT = "보관함은 사용 3일 전까지 신청한다.";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    final RetrievalService retrievalService = mock(RetrievalService.class);
    final ChatPort chatPort = mock(ChatPort.class);
    final PostFileService postFileService = mock(PostFileService.class);
    final List<ChatStage> stages = new ArrayList<>();

    @BeforeEach
    void commonStubs() {
        when(retrievalService.isStillValid(any())).thenReturn(true);
        when(retrievalService.isSelectable(any(), any())).thenReturn(true);
        when(postFileService.getAll(1L)).thenReturn(List.of(new PostFileResponse(7L, "안내.pdf", 30),
                new PostFileResponse(8L, "부록.pdf", 5)));
    }

    AnswerService service() {
        ChatProperties properties = new ChatProperties(2500, 0.67, 1,
                new ChatProperties.Queue(5, Duration.ofMinutes(5)), List.of());
        return new AnswerService(retrievalService, new PromptBuilder(), chatPort, new CitationValidator(),
                postFileService, properties);
    }

    ChatAnswerResponse ask() {
        return service().answer(REQUEST_ID, new ChatQueryRequest(QUESTION, null), stages::add);
    }

    ChatAnswerResponse askSelected() {
        return service().answer(REQUEST_ID, new ChatQueryRequest(QUESTION, new ChatQueryRequest.Selected(1L, 1L, false)),
                stages::add);
    }

    /** 점수 하한을 넘는 검색 결과를 준다. */
    void retrieved(ChunkDocument... chunks) {
        context(context(0.9, false, false, chunks));
    }

    void context(RetrievedContext context) {
        when(retrievalService.retrieve(QUESTION)).thenReturn(context);
    }

    void selected(RetrievedContext context) {
        when(retrievalService.retrieveSelected(1L, 1L)).thenReturn(Optional.of(context));
    }

    static RetrievedContext context(Double score, boolean clauseMatched, boolean essentialDropped,
            ChunkDocument... chunks) {
        return new RetrievedContext(Arrays.stream(chunks).map(c -> new ContextChunk(true, c, null)).toList(), score,
                clauseMatched, essentialDropped);
    }

    void modelReturns(String content) {
        when(chatPort.generate(any())).thenReturn(new ChatCompletion(content, true, 100, 50));
    }

    /** 모델을 정확히 한 번 불렀는지 확인한다. */
    void verifyModelCalledOnce() {
        verify(chatPort).generate(any());
    }

    void assertNoEvidence(ChatAnswerResponse response) {
        assertThat(response.status()).isEqualTo(AnswerStatus.NO_EVIDENCE);
        assertThat(response.requestId()).isEqualTo(REQUEST_ID);
        assertThat(response.answer()).isNull();
        assertThat(response.citations()).isEmpty();
        assertThat(response.choices()).isEmpty();
    }

    /** 점수 하한을 넘는 검색 결과를 주고 {@code question}을 묻는다. */
    ChatAnswerResponse ask(String question, ChunkDocument... chunks) {
        when(retrievalService.retrieve(question)).thenReturn(context(0.9, false, false, chunks));
        return service().answer(REQUEST_ID, new ChatQueryRequest(question, null), stages::add);
    }

    /** 되묻기에서 1번 글의 1번 청크를 고른 요청. */
    ChatAnswerResponse askSelected(String question, ChunkDocument... chunks) {
        selected(context(null, false, false, chunks));
        return service().answer(REQUEST_ID,
                new ChatQueryRequest(question, new ChatQueryRequest.Selected(1L, 1L, false)), stages::add);
    }

    /** 대상이 {@link #QUESTION}, {@link #CONTENT}와 같은 용어인 답. */
    @SafeVarargs
    static String answered(String answer, Map<String, String>... evidence) {
        return output("ANSWERED", List.of(evidence), List.of(), answer);
    }

    @SafeVarargs
    static String answeredAbout(List<String> questionTarget, List<String> evidenceTarget, String answer,
            Map<String, String>... evidence) {
        return output(questionTarget, List.of(evidence), evidenceTarget, "ANSWERED", List.of(), answer);
    }

    @SafeVarargs
    static String conflict(Map<String, String>... evidence) {
        return output("CONFLICT", List.of(evidence), List.of(), "");
    }

    static String clarification(String... candidates) {
        return output("NEEDS_CLARIFICATION", List.of(), List.of(candidates), "");
    }

    static Map<String, String> evidence(String sourceId, String quote) {
        Map<String, String> evidence = new LinkedHashMap<>();
        evidence.put("sourceId", sourceId);
        evidence.put("quote", quote);
        return evidence;
    }

    static String output(String result, List<Map<String, String>> evidence, List<String> candidates, String answer) {
        // 답이 아닌 결과는 용어를 비교하지 않으므로 대상을 비운다
        List<String> target = "ANSWERED".equals(result) ? List.of("보관함") : List.of();
        return output(target, evidence, target, result, candidates, answer);
    }

    static String output(List<String> questionTarget, List<Map<String, String>> evidence, List<String> evidenceTarget,
            String result, List<String> candidates, String answer) {
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("questionTarget", questionTarget);
        output.put("evidence", evidence);
        output.put("evidenceTarget", evidenceTarget);
        output.put("result", result);
        output.put("candidates", candidates);
        output.put("answer", answer);
        return JSON.writeValueAsString(output);
    }

    static ChunkDocument doc(long chunkId) {
        return doc(chunkId, CONTENT);
    }

    static ChunkDocument doc(long chunkId, String content) {
        return chunk(1, chunkId).title("보관함").content(content).manual().build();
    }

    static ChunkDocument detailed(ChunkDocument base, List<String> categoryPath, String clauseNo,
            LocalDate effectiveFrom) {
        return new ChunkDocument(base.boardId(), base.postId(), base.chunkId(), base.parentId(), base.type(),
                categoryPath, base.title(), base.content(), base.breadcrumbText(), clauseNo, base.fileId(),
                base.sourceAnchor(), base.relations(), effectiveFrom, base.effectiveTo(), null);
    }
}
