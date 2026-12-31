package com.easypolicy.chat.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.easypolicy.chat.dto.ChatAnswerResponse.Choice;
import com.easypolicy.chat.dto.ChatAnswerResponse.Citation;
import com.easypolicy.chat.dto.ChatAnswerResponse.SourceFile;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** 답변 본문의 JSON 형식과 상태별 null·빈 목록 규칙. 기대값은 API 계약 4절의 표와 문장이다. */
class ChatAnswerResponseTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final Citation CITATION = new Citation("S1", 3L, 25L, "연차휴가", List.of("휴가규정"), "제25조",
            LocalDate.of(2026, 1, 1), List.of("연차휴가를 사용하려는 직원은 사용 3일 전까지 신청하여야 한다."),
            List.of(new SourceFile(7L, "휴가규정.pdf", 12, 13)), null);

    @Test
    void 답변은_계약의_예시와_같은_JSON이다() {
        assertJson(ChatAnswerResponse.answered("0b9f6c1e", "연차휴가는 사용 3일 전까지 신청해야 합니다.",
                List.of(CITATION)), """
                {"requestId":"0b9f6c1e","status":"ANSWERED",
                 "answer":"연차휴가는 사용 3일 전까지 신청해야 합니다.","message":null,
                 "citations":[{"id":"S1","postId":3,"chunkId":25,"title":"연차휴가","categoryPath":["휴가규정"],
                   "clauseNo":"제25조","effectiveFrom":"2026-01-01",
                   "quotes":["연차휴가를 사용하려는 직원은 사용 3일 전까지 신청하여야 한다."],
                   "files":[{"fileId":7,"name":"휴가규정.pdf","pageStart":12,"pageEnd":13}],"content":null}],
                 "choices":[]}""");
    }

    @Test
    void 직접_작성한_출처는_없는_값이_null이고_파일이_빈_목록이다() {
        var written = new Citation("S1", 3L, 26L, "병가", List.of(), null, null, List.of("병가는 연 60일이다."),
                List.of(), "병가는 연 60일이다.");

        assertJson(ChatAnswerResponse.answered("r", "60일입니다.", List.of(written)), """
                {"requestId":"r","status":"ANSWERED","answer":"60일입니다.","message":null,
                 "citations":[{"id":"S1","postId":3,"chunkId":26,"title":"병가","categoryPath":[],"clauseNo":null,
                   "effectiveFrom":null,"quotes":["병가는 연 60일이다."],"files":[],"content":"병가는 연 60일이다."}],
                 "choices":[]}""");
    }

    @Test
    void 근거_없음() {
        assertJson(ChatAnswerResponse.noEvidence("r"), """
                {"requestId":"r","status":"NO_EVIDENCE","answer":null,
                 "message":"발행된 규정에서 답을 찾지 못했습니다. 담당 부서에 문의해주세요.","citations":[],"choices":[]}""");
    }

    @Test
    void 상충() {
        var response = ChatAnswerResponse.conflict("r", List.of(CITATION, CITATION));

        assertThat(response.status()).isEqualTo(AnswerStatus.CONFLICT);
        assertThat(response.answer()).isNull();
        assertThat(response.message())
                .isEqualTo("규정의 내용이 서로 달라 답을 정할 수 없습니다. 아래 근거를 확인하고 담당 부서에 문의해주세요.");
        assertThat(response.citations()).hasSize(2);
        assertThat(response.choices()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 4})
    void 되묻기(int count) {
        var choice = new Choice(3L, 25L, "휴가규정 > 연차휴가 · 제25조 · 12쪽", false);

        var response = ChatAnswerResponse.needsClarification("r", Collections.nCopies(count, choice));

        assertThat(response.status()).isEqualTo(AnswerStatus.NEEDS_CLARIFICATION);
        assertThat(response.answer()).isNull();
        assertThat(response.message()).isEqualTo("어느 항목을 물으셨나요? 하나를 골라주세요.");
        assertThat(response.citations()).isEmpty();
        assertThat(response.choices()).hasSize(count);
    }

    @Test
    void 확인은_문서의_용어를_넣은_문장과_선택지다() {
        var response = ChatAnswerResponse.needsConfirmation("r", List.of("당직 수당"),
                List.of(new Choice(3L, 25L, "당직 수당", true)));

        assertJson(response, """
                {"requestId":"r","status":"NEEDS_CONFIRMATION","answer":null,
                 "message":"질문하신 용어와 문서의 용어가 다릅니다. 문서에 있는 내용은 '당직 수당'입니다. 이 내용을 볼까요?",
                 "citations":[],"choices":[{"postId":3,"chunkId":25,"label":"당직 수당","sourceOnly":true}]}""");
    }

    @Test
    void 대상을_찾지_못한_확인은_제목을_쉼표로_이은_다른_문장이다() {
        var response = ChatAnswerResponse.needsTargetConfirmation("r", List.of("당직 수당", "교대 근무"),
                List.of(new Choice(3L, 25L, "당직 수당", true), new Choice(3L, 26L, "교대 근무", true)));

        assertJson(response, """
                {"requestId":"r","status":"NEEDS_CONFIRMATION","answer":null,
                 "message":"질문하신 내용에 맞는 규정인지 확인이 필요합니다. 문서에 있는 내용은 '당직 수당, 교대 근무'입니다. 이 내용을 볼까요?",
                 "citations":[],"choices":[{"postId":3,"chunkId":25,"label":"당직 수당","sourceOnly":true},
                   {"postId":3,"chunkId":26,"label":"교대 근무","sourceOnly":true}]}""");
    }

    @Test
    void 대상을_찾지_못한_확인도_개수와_sourceOnly가_맞아야_한다() {
        var confirm = new Choice(3L, 25L, "이름", true);
        var clarify = new Choice(3L, 25L, "이름", false);
        List<String> titles = List.of("당직 수당");

        assertThatThrownBy(() -> ChatAnswerResponse.needsTargetConfirmation("r", titles, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatAnswerResponse.needsTargetConfirmation("r", titles,
                Collections.nCopies(5, confirm))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatAnswerResponse.needsTargetConfirmation("r", titles, List.of(clarify)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatAnswerResponse.needsTargetConfirmation("r", List.of(), List.of(confirm)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "질문하신 용어와 문서의 용어가 다릅니다. 문서에 있는 내용은 '당직 수당'입니다. 이 내용을 볼까요?",
            "질문하신 내용에 맞는 규정인지 확인이 필요합니다. 문서에 있는 내용은 '당직 수당'입니다. 이 내용을 볼까요?"})
    void 확인은_계약의_두_문장으로_만들_수_있다(String message) {
        var response = new ChatAnswerResponse("r", AnswerStatus.NEEDS_CONFIRMATION, null, message, List.of(),
                List.of(new Choice(3L, 25L, "당직 수당", true)));

        assertThat(response.message()).isEqualTo(message);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "확인이 필요합니다. 문서에 있는 내용은 '당직 수당'입니다. 이 내용을 볼까요?",
            "질문하신 내용에 맞는 규정인지 확인이 필요합니다. 문서에 있는 내용은 ''입니다. 이 내용을 볼까요?",
            "질문하신 내용에 맞는 규정인지 확인이 필요합니다. 문서에 있는 내용은 '당직 수당'입니다."})
    void 확인은_다른_문장으로_만들_수_없다(String message) {
        assertThatThrownBy(() -> new ChatAnswerResponse("r", AnswerStatus.NEEDS_CONFIRMATION, null, message,
                List.of(), List.of(new Choice(3L, 25L, "당직 수당", true))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 원문_안내는_제목을_넣은_고정_문장의_답변이다() {
        var response = ChatAnswerResponse.original("r", CITATION);

        assertThat(response.status()).isEqualTo(AnswerStatus.ANSWERED);
        assertThat(response.answer())
                .isEqualTo("질문에 대한 답이 아니라 문서의 '연차휴가' 원문입니다. 질문하신 내용에 해당하는지 확인해주세요.");
        assertThat(response.message()).isNull();
        assertThat(response.citations()).containsExactly(CITATION);
    }

    @Test
    void 확인과_되묻기의_선택지는_개수와_sourceOnly가_맞아야_한다() {
        var confirm = new Choice(3L, 25L, "이름", true);
        var clarify = new Choice(3L, 25L, "이름", false);
        List<String> terms = List.of("당직 수당");

        assertThat(ChatAnswerResponse.needsConfirmation("r", terms, Collections.nCopies(4, confirm)).choices())
                .hasSize(4);
        assertThatThrownBy(() -> ChatAnswerResponse.needsConfirmation("r", terms, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatAnswerResponse.needsConfirmation("r", terms, Collections.nCopies(5, confirm)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatAnswerResponse.needsConfirmation("r", terms, List.of(clarify)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatAnswerResponse.needsConfirmation("r", List.of(), List.of(confirm)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatAnswerResponse.needsClarification("r", List.of(clarify, confirm)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void 답이_없는_답변은_만들_수_없다(String answer) {
        assertThatThrownBy(() -> ChatAnswerResponse.answered("r", answer, List.of(CITATION)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 출처와_선택지의_개수가_계약을_벗어나면_만들_수_없다() {
        var choice = new Choice(3L, 25L, "이름", false);

        assertThatThrownBy(() -> ChatAnswerResponse.answered("r", "답", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatAnswerResponse.conflict("r", List.of(CITATION)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatAnswerResponse.needsClarification("r", List.of(choice)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatAnswerResponse.needsClarification("r", Collections.nCopies(5, choice)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 생성자로도_계약을_벗어난_응답을_만들_수_없다() {
        assertThatThrownBy(() -> new ChatAnswerResponse("r", AnswerStatus.NO_EVIDENCE, "답",
                AnswerStatus.NO_EVIDENCE.message(), List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChatAnswerResponse("r", AnswerStatus.NO_EVIDENCE, null, "다른 문장",
                List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChatAnswerResponse("r", AnswerStatus.NO_EVIDENCE, null,
                AnswerStatus.NO_EVIDENCE.message(), List.of(CITATION), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChatAnswerResponse("r", AnswerStatus.ANSWERED, "답", null, List.of(CITATION),
                List.of(new Choice(3L, 25L, "이름", false)))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 목록은_복사해_바꿀_수_없다() {
        var citations = new ArrayList<>(List.of(CITATION));
        var response = ChatAnswerResponse.answered("r", "답", citations);

        citations.clear();

        assertThat(response.citations()).containsExactly(CITATION);
        assertThatThrownBy(() -> response.citations().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void 진행_단계_JSON() {
        assertThat(ChatStage.values()).extracting(Enum::name).containsExactly("QUEUED", "GENERATING", "VERIFYING");
        assertThat(MAPPER.writeValueAsString(new ChatProgressResponse(ChatStage.QUEUED)))
                .isEqualTo("{\"stage\":\"QUEUED\"}");
    }

    /** null 필드까지 정확히 같아야 한다. */
    private static void assertJson(ChatAnswerResponse response, String expected) {
        assertThat(MAPPER.readTree(MAPPER.writeValueAsString(response))).isEqualTo(MAPPER.readTree(expected));
    }
}
