package com.easypolicy.chat.service;

import static com.easypolicy.search.SearchFixtures.chunk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.ai.port.ChatModelException;
import com.easypolicy.ai.port.ChatPrompt;
import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.chat.code.ChatExceptionCode;
import com.easypolicy.chat.dto.AnswerStatus;
import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.chat.dto.ChatStage;
import com.easypolicy.global.error.code.ExceptionCode;
import com.easypolicy.global.error.code.SystemExceptionCode;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.SearchException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 모델 호출 조건, 단계 알림, 응답 조립, 되묻기, 유효성 재확인, 오류 변환. */
@ExtendWith(OutputCaptureExtension.class)
class AnswerServiceTest extends AnswerTestSupport {

    private static final ChatQueryRequest SELECTED_REQUEST =
            new ChatQueryRequest(QUESTION, new ChatQueryRequest.Selected(1L, 1L, false));

    // ---- 모델 호출 전 ----

    @Test
    void 근거_청크가_없으면_모델을_부르지_않는다() {
        context(context(0.9, true, false));

        assertNoEvidence(ask());

        verifyNoInteractions(chatPort);
        assertThat(stages).containsExactly(ChatStage.GENERATING);
    }

    @Test
    void 필수_근거가_빠졌으면_점수와_조항이_맞아도_모델을_부르지_않는다() {
        context(context(0.99, true, true, doc(1)));

        assertNoEvidence(ask());

        verifyNoInteractions(chatPort);
    }

    @Test
    void 점수가_없고_조항도_맞지_않으면_모델을_부르지_않는다() {
        context(context(null, false, false, doc(1)));

        assertNoEvidence(ask());

        verifyNoInteractions(chatPort);
    }

    @Test
    void 점수가_하한_바로_아래면_모델을_부르지_않는다() {
        context(context(0.6699999, false, false, doc(1)));

        assertNoEvidence(ask());

        verifyNoInteractions(chatPort);
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.67, 0.6700001})
    void 점수가_하한_이상이면_모델을_한_번_부른다(double score) {
        context(context(score, false, false, doc(1)));
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));

        assertThat(ask().status()).isEqualTo(AnswerStatus.ANSWERED);

        verifyModelCalledOnce();
    }

    @Test
    void 조항_번호가_맞으면_하한_미만이어도_모델을_부른다() {
        context(context(0.1, true, false, doc(1)));
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));

        assertThat(ask().status()).isEqualTo(AnswerStatus.ANSWERED);

        verifyModelCalledOnce();
    }

    @Test
    void 조항_번호가_맞으면_점수가_없어도_모델을_부른다() {
        context(context(null, true, false, doc(1)));
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));

        assertThat(ask().status()).isEqualTo(AnswerStatus.ANSWERED);

        verifyModelCalledOnce();
    }

    @Test
    void 모델이_근거_없음을_내면_한_번만_부르고_유보한다() {
        retrieved(doc(1));
        modelReturns(output("NO_EVIDENCE", List.of(), List.of(), ""));

        assertNoEvidence(ask());

        verifyModelCalledOnce();
    }

    @Test
    void 모델_입력에는_이번_질문과_검색한_근거를_담는다() {
        retrieved(doc(1), doc(2, "화분은 창가에 둔다."));
        modelReturns(output("NO_EVIDENCE", List.of(), List.of(), ""));

        ask();

        ArgumentCaptor<ChatPrompt> prompt = ArgumentCaptor.forClass(ChatPrompt.class);
        verify(chatPort).generate(prompt.capture());
        assertThat(prompt.getValue().user()).contains(QUESTION, CONTENT, "화분은 창가에 둔다.", "id=\"S1\"", "id=\"S2\"");
    }

    // ---- 고른 청크 ----

    @Test
    void 고른_청크는_점수_하한_없이_모델을_부르고_검색하지_않는다() {
        selected(context(null, false, false, doc(1)));
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));

        assertThat(askSelected().status()).isEqualTo(AnswerStatus.ANSWERED);

        verifyModelCalledOnce();
        verify(retrievalService, never()).retrieve(any());
    }

    @Test
    void 고른_청크가_없어졌으면_만료_오류이고_모델을_부르지_않는다() {
        when(retrievalService.retrieveSelected(1L, 1L)).thenReturn(Optional.empty());

        assertCode(this::askSelected, ChatExceptionCode.CHAT_SELECTION_EXPIRED);

        verifyNoInteractions(chatPort);
    }

    @Test
    void 고른_청크의_필수_근거가_빠졌으면_모델을_부르지_않는다() {
        selected(context(null, false, true, doc(1)));

        assertNoEvidence(askSelected());

        verifyNoInteractions(chatPort);
    }

    @Test
    void 고른_청크가_담긴_요청에는_되묻지_않는다() {
        selected(context(null, false, false, doc(1), doc(2)));
        modelReturns(clarification("S1", "S2"));

        assertNoEvidence(askSelected());

        verifyModelCalledOnce();
    }

    @Test
    void 선택이_없으면_확인은_아무것도_부르지_않는다() {
        service().requireSelectable(new ChatQueryRequest(QUESTION, null));

        verifyNoInteractions(retrievalService, chatPort, postFileService);
    }

    @Test
    void 선택할_수_있는_청크면_확인을_통과한다() {
        service().requireSelectable(SELECTED_REQUEST);

        verify(retrievalService).isSelectable(1L, 1L);
        verifyNoInteractions(chatPort);
    }

    @Test
    void 선택할_수_없는_청크면_확인이_만료_오류다() {
        when(retrievalService.isSelectable(1L, 1L)).thenReturn(false);

        assertCode(() -> service().requireSelectable(SELECTED_REQUEST), ChatExceptionCode.CHAT_SELECTION_EXPIRED);
    }

    // ---- 단계 알림 ----

    @Test
    void 생성_단계를_검색_전에_알리고_검증_단계를_모델_호출_뒤에_알린다() {
        List<String> events = new ArrayList<>();
        when(retrievalService.retrieve(QUESTION)).thenAnswer(invocation -> {
            events.add("retrieve");
            return context(0.9, false, false, doc(1));
        });
        when(chatPort.generate(any())).thenAnswer(invocation -> {
            events.add("model");
            return new ChatCompletion(answered("3일 전까지입니다.", evidence("S1", CONTENT)), true, 1, 1);
        });

        service().answer(REQUEST_ID, new ChatQueryRequest(QUESTION, null), stage -> events.add(stage.name()));

        assertThat(events).containsExactly("GENERATING", "retrieve", "model", "VERIFYING");
    }

    // ---- 응답 ----

    @Test
    void 직접_작성한_청크의_출처는_본문_전체를_담고_파일이_없다() {
        ChunkDocument manual = detailed(doc(1, CONTENT + " 그 밖은 따로 정한다."), List.of("생활 안내", "시설"), "제4조",
                LocalDate.of(2026, 1, 1));
        retrieved(manual);
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));

        ChatAnswerResponse response = ask();

        assertThat(response.requestId()).isEqualTo(REQUEST_ID);
        assertThat(response.answer()).isEqualTo("3일 전까지입니다.");
        assertThat(response.citations()).containsExactly(new ChatAnswerResponse.Citation("S1", 1L, 1L, "보관함",
                List.of("생활 안내", "시설"), "제4조", LocalDate.of(2026, 1, 1), List.of(CONTENT), List.of(),
                manual.content()));
    }

    @Test
    void 출처_앵커가_없는_청크도_직접_작성한_청크로_다룬다() {
        retrieved(chunk(1, 1).title("보관함").content(CONTENT).build());
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));

        ChatAnswerResponse.Citation citation = ask().citations().getFirst();

        assertThat(citation.files()).isEmpty();
        assertThat(citation.content()).isEqualTo(CONTENT);
    }

    @Test
    void PDF_청크의_출처는_파일_이름과_쪽을_담고_본문은_null이다() {
        retrieved(chunk(1, 1).title("보관함").content(CONTENT).pdf(8, 2, 3).build());
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));

        ChatAnswerResponse.Citation citation = ask().citations().getFirst();

        assertThat(citation.files()).containsExactly(new ChatAnswerResponse.SourceFile(8L, "부록.pdf", 2, 3));
        assertThat(citation.content()).isNull();
        assertThat(citation.clauseNo()).isNull();
        assertThat(citation.effectiveFrom()).isNull();
    }

    @Test
    void 같은_청크의_근거는_출처_하나로_묶고_준_ID를_그대로_쓴다() {
        retrieved(doc(1, "안내문이다."), doc(2, "신청은 3일 전이다. 반납은 5일 안이다."));
        modelReturns(answered("3일 전이고 5일 안입니다.", evidence("S2", "신청은 3일 전이다."),
                evidence("S2", "반납은 5일 안이다.")));

        List<ChatAnswerResponse.Citation> citations = ask().citations();

        assertThat(citations).extracting(ChatAnswerResponse.Citation::id).containsExactly("S2");
        assertThat(citations.getFirst().chunkId()).isEqualTo(2L);
        assertThat(citations.getFirst().quotes()).containsExactly("신청은 3일 전이다.", "반납은 5일 안이다.");
    }

    // ---- 되묻기 ----

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4})
    void 후보가_2개에서_4개면_되묻는다(int count) {
        retrieved(numbered(6));
        modelReturns(clarification(LongStream.rangeClosed(1, count).mapToObj(i -> "S" + i).toArray(String[]::new)));

        ChatAnswerResponse response = ask();

        assertThat(response.status()).isEqualTo(AnswerStatus.NEEDS_CLARIFICATION);
        assertThat(response.answer()).isNull();
        assertThat(response.citations()).isEmpty();
        assertThat(response.choices()).extracting(ChatAnswerResponse.Choice::chunkId)
                .containsExactlyInAnyOrderElementsOf(LongStream.rangeClosed(1, count).boxed().toList());
        assertThat(response.choices()).extracting(ChatAnswerResponse.Choice::postId).containsOnly(1L);
        verifyModelCalledOnce();
    }

    @Test
    void 후보가_5개_이상이면_근거_순서가_앞선_4개를_쓴다() {
        retrieved(numbered(6));
        modelReturns(clarification("S6", "S5", "S4", "S3", "S2", "S1"));

        assertThat(ask().choices()).extracting(ChatAnswerResponse.Choice::chunkId).containsExactly(1L, 2L, 3L, 4L);
    }

    @Test
    void 준_적_없는_ID와_중복은_세지_않는다() {
        retrieved(numbered(3));
        modelReturns(clarification("S1", "S9", "S2", "S1"));

        assertThat(ask().choices()).extracting(ChatAnswerResponse.Choice::chunkId).containsExactlyInAnyOrder(1L, 2L);
    }

    @Test
    void 유효한_후보가_1개_이하면_유보한다() {
        retrieved(numbered(3));
        modelReturns(clarification("S1", "S1", "S9", "S0"));

        assertNoEvidence(ask());
    }

    @Test
    void 되묻기의_근거_문장이_원문에_없으면_유보한다() {
        retrieved(numbered(3));
        modelReturns(output("NEEDS_CLARIFICATION", List.of(evidence("S1", "원문에 없는 문장")), List.of("S1", "S2"), ""));

        assertNoEvidence(ask());
    }

    @Test
    void 선택지_이름은_상위_분류_제목_조항_번호_쪽이고_없는_값은_뺀다() {
        ChunkDocument full = detailed(chunk(1, 1).title("보관함").content(CONTENT).pdf(7, 12, 13).build(),
                List.of("생활 안내", "시설"), "제4조", null);
        ChunkDocument bare = chunk(1, 2).title("화분").content("화분은 창가에 둔다.").manual().build();
        retrieved(full, bare);
        modelReturns(clarification("S1", "S2"));

        assertThat(ask().choices()).extracting(ChatAnswerResponse.Choice::label)
                .containsExactly("생활 안내 > 시설 > 보관함 · 제4조 · 12쪽", "화분");
    }

    @Test
    void 이름이_같은_선택지만_본문_앞_30자를_붙인다() {
        String first = "가나다라마바사아자차카타파하거너더러머버서어저처커터퍼허고노도로모";
        String second = "나가다라마바사아자차카타파하거너더러머버서어저처커터퍼허고노도로모";
        retrieved(doc(1, first), doc(2, second), chunk(1, 3).title("화분").content("화분은 창가에 둔다.").manual().build());
        modelReturns(clarification("S1", "S2", "S3"));

        List<String> labels = ask().choices().stream().map(ChatAnswerResponse.Choice::label).toList();

        assertThat(labels.get(0)).startsWith("보관함").contains(first.substring(0, 30))
                .doesNotContain(first.substring(0, 31));
        assertThat(labels.get(1)).startsWith("보관함").contains(second.substring(0, 30))
                .doesNotContain(second.substring(0, 31));
        assertThat(labels.get(2)).isEqualTo("화분");
    }

    @Test
    void 본문_앞_30자도_같으면_순번으로_구별한다() {
        retrieved(doc(1), doc(2));
        modelReturns(clarification("S1", "S2"));

        List<String> labels = ask().choices().stream().map(ChatAnswerResponse.Choice::label).toList();

        assertThat(labels).hasSize(2).doesNotHaveDuplicates().allSatisfy(label -> assertThat(label)
                .startsWith("보관함").contains(CONTENT).containsPattern("[12]\\)?$"));
    }

    // ---- 응답 직전 재확인 ----

    static Stream<String> resultsWithSources() {
        return Stream.of(answered("3일 전까지입니다.", evidence("S1", CONTENT)),
                conflict(evidence("S1", CONTENT), evidence("S2", CONTENT)),
                clarification("S1", "S2"));
    }

    @ParameterizedTest
    @MethodSource("resultsWithSources")
    void 응답_직전에_유효하지_않게_되면_다시_조회하지_않고_유보한다(String output) {
        retrieved(doc(1), doc(2));
        modelReturns(output);
        when(retrievalService.isStillValid(any())).thenReturn(false);

        assertNoEvidence(ask());

        verify(retrievalService).retrieve(QUESTION);
        verifyModelCalledOnce();
    }

    @Test
    void 유효성은_파일_이름_조회_뒤에_응답에_담는_출처만_확인한다() {
        ChunkDocument unused = doc(1, "안내문이다.");
        ChunkDocument used = chunk(1, 2).title("보관함").content(CONTENT).pdf(7, 1, 1).build();
        retrieved(unused, used);
        modelReturns(answered("3일 전까지입니다.", evidence("S2", CONTENT)));

        ask();

        InOrder order = inOrder(postFileService, retrievalService);
        order.verify(postFileService).getAll(1L);
        assertValidated(order, used);
    }

    @Test
    void 되묻기는_후보_청크의_유효성을_확인한다() {
        retrieved(doc(1), doc(2), doc(3));
        modelReturns(clarification("S1", "S3"));

        ask();

        assertValidated(inOrder(retrievalService), doc(1), doc(3));
    }

    @Test
    void 파일_이름_조회_사이에_글이_없어지면_유보한다() {
        retrieved(chunk(1, 1).title("보관함").content(CONTENT).pdf(7, 1, 1).build());
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));
        when(postFileService.getAll(1L)).thenReturn(List.of());
        when(retrievalService.isStillValid(any())).thenReturn(false);

        assertNoEvidence(ask());
    }

    // ---- 오류 ----

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(new EmbeddingException(EmbeddingException.Reason.TIMEOUT, "x"),
                        ChatExceptionCode.CHAT_TIMEOUT),
                Arguments.of(new EmbeddingException(EmbeddingException.Reason.UNAVAILABLE, "x"),
                        ChatExceptionCode.CHAT_UNAVAILABLE),
                Arguments.of(new EmbeddingException(EmbeddingException.Reason.INPUT_TOO_LONG, "x"),
                        SystemExceptionCode.INTERNAL_ERROR),
                Arguments.of(new EmbeddingException(EmbeddingException.Reason.INVALID, "x"),
                        SystemExceptionCode.INTERNAL_ERROR),
                Arguments.of(new SearchException(SearchException.Reason.UNAVAILABLE, "x"),
                        ChatExceptionCode.CHAT_UNAVAILABLE),
                Arguments.of(new SearchException(SearchException.Reason.REJECTED, "x"),
                        SystemExceptionCode.INTERNAL_ERROR),
                Arguments.of(new SearchException(SearchException.Reason.PROFILE_MISMATCH, "x"),
                        SystemExceptionCode.INTERNAL_ERROR));
    }

    @ParameterizedTest
    @MethodSource("failures")
    void 검색_단계의_실패를_오류_코드로_바꾼다(RuntimeException failure, ExceptionCode code) {
        when(retrievalService.retrieve(QUESTION)).thenThrow(failure);

        assertCode(this::ask, code);

        verifyNoInteractions(chatPort);
    }

    static Stream<Arguments> modelFailures() {
        return Stream.of(
                Arguments.of(ChatModelException.Reason.TIMEOUT, ChatExceptionCode.CHAT_TIMEOUT),
                Arguments.of(ChatModelException.Reason.UNAVAILABLE, ChatExceptionCode.CHAT_UNAVAILABLE),
                Arguments.of(ChatModelException.Reason.INVALID, SystemExceptionCode.INTERNAL_ERROR));
    }

    @ParameterizedTest
    @MethodSource("modelFailures")
    void 모델_호출의_실패를_오류_코드로_바꾸고_다시_부르지_않는다(ChatModelException.Reason reason, ExceptionCode code) {
        retrieved(doc(1));
        when(chatPort.generate(any())).thenThrow(new ChatModelException(reason, "x"));

        assertCode(this::ask, code);

        verifyModelCalledOnce();
        assertThat(stages).containsExactly(ChatStage.GENERATING);
    }

    @Test
    void 취소는_결과나_다른_오류로_바꾸지_않는다() {
        retrieved(doc(1));
        ChatModelException cancelled = new ChatModelException(ChatModelException.Reason.CANCELLED, "x");
        when(chatPort.generate(any())).thenThrow(cancelled);

        assertThatThrownBy(this::ask).isSameAs(cancelled);
    }

    @Test
    void 고른_청크_조회의_ES_연결_실패는_이용_불가다() {
        when(retrievalService.retrieveSelected(1L, 1L))
                .thenThrow(new SearchException(SearchException.Reason.UNAVAILABLE, "x"));

        assertCode(this::askSelected, ChatExceptionCode.CHAT_UNAVAILABLE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNAVAILABLE", "REJECTED"})
    void 선택_확인의_ES_실패를_오류_코드로_바꾼다(SearchException.Reason reason) {
        when(retrievalService.isSelectable(1L, 1L)).thenThrow(new SearchException(reason, "x"));

        assertCode(() -> service().requireSelectable(SELECTED_REQUEST), reason == SearchException.Reason.UNAVAILABLE
                ? ChatExceptionCode.CHAT_UNAVAILABLE : SystemExceptionCode.INTERNAL_ERROR);
    }

    // ---- 비밀 유지 ----

    static Stream<String> secretOutputs() {
        String quote = "비밀근거 본문이다.";
        return Stream.of(
                answered("비밀출력 답", evidence("S1", quote)),
                answered("비밀출력 99일", evidence("S1", quote)),
                answered("비밀출력 답", evidence("S1", "비밀출력 가짜 근거")),
                "{\"result\": 비밀출력",
                "비밀출력",
                output("비밀출력", List.of(), List.of(), ""),
                answeredAbout(List.of("비밀출력"), List.of("보관함"), "답", evidence("S1", quote)),
                answeredAbout(List.of("보관함"), List.of("비밀출력"), "답", evidence("S1", quote)),
                answeredAbout(List.of("보관함"), List.of("비밀근거"), "비밀출력 답", evidence("S1", quote)));
    }

    @ParameterizedTest
    @MethodSource("secretOutputs")
    void 질문_근거_모델_출력을_로그에_남기지_않는다(String modelOutput, CapturedOutput logs) {
        String question = "비밀질문 보관함";
        when(retrievalService.retrieve(question)).thenReturn(context(0.9, false, false, doc(1, "비밀근거 본문이다.")));
        modelReturns(modelOutput);

        service().answer(REQUEST_ID, new ChatQueryRequest(question, null), stages::add);

        assertThat(logs.getAll()).doesNotContain("비밀질문", "비밀근거", "비밀출력");
    }

    @Test
    void 실패한_요청의_예외와_로그에_질문과_근거가_없다(CapturedOutput logs) {
        String question = "비밀질문 보관함";
        when(retrievalService.retrieve(question)).thenReturn(context(0.9, false, false, doc(1, "비밀근거 본문이다.")));
        when(chatPort.generate(any()))
                .thenThrow(new ChatModelException(ChatModelException.Reason.INVALID, "모델 응답 오류"));

        Throwable thrown = catchThrowable(() -> service()
                .answer(REQUEST_ID, new ChatQueryRequest(question, null), stages::add));

        assertThat(thrown).isInstanceOf(ApplicationException.class);
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            assertThat(String.valueOf(cause.getMessage())).doesNotContain("비밀질문", "비밀근거");
        }
        assertThat(logs.getAll()).doesNotContain("비밀질문", "비밀근거");
    }

    private void assertValidated(InOrder order, ChunkDocument... expected) {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<ChunkDocument>> captor = ArgumentCaptor.forClass(Collection.class);
        order.verify(retrievalService).isStillValid(captor.capture());
        assertThat(captor.getValue()).extracting(ChunkDocument::documentId).containsExactlyInAnyOrderElementsOf(
                Stream.of(expected).map(ChunkDocument::documentId).toList());
    }

    private static ChunkDocument[] numbered(int count) {
        return LongStream.rangeClosed(1, count)
                .mapToObj(id -> chunk(1, id).title("항목 " + id).content(CONTENT).manual().build())
                .toArray(ChunkDocument[]::new);
    }

    private static void assertCode(Runnable call, ExceptionCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApplicationException.class,
                e -> assertThat(e.getExceptionCode()).isEqualTo(code));
    }
}
