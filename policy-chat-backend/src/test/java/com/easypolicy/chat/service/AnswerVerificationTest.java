package com.easypolicy.chat.service;

import static com.easypolicy.search.SearchFixtures.chunk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.chat.dto.AnswerStatus;
import com.easypolicy.chat.dto.ChatAnswerResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 모델 출력의 코드 검사. 하나라도 어기면 답 전체를 버린다. */
class AnswerVerificationTest extends AnswerTestSupport {

    private static final String SECOND = "화분은 창가에 둔다.";

    // ---- 형식 ----

    @Test
    void 끝까지_받지_못한_출력은_내용이_맞아도_유보한다() {
        retrieved(doc(1));
        when(chatPort.generate(any())).thenReturn(
                new ChatCompletion(answered("3일 전까지입니다.", evidence("S1", CONTENT)), false, 100, 400));

        assertNoEvidence(ask());

        verifyModelCalledOnce();
    }

    private static final String VALID_EVIDENCE = "[{\"sourceId\":\"S1\",\"quote\":\"" + CONTENT + "\"}]";
    private static final String VALID = "{\"questionTarget\":[\"보관함\"],\"evidence\":" + VALID_EVIDENCE
            + ",\"evidenceTarget\":[\"보관함\"],\"result\":\"ANSWERED\",\"candidates\":[],\"answer\":\"신청\"}";

    // 아래 형식 위반 사례의 바탕이 그 자체로는 통과해야 사례가 뜻을 가진다
    @Test
    void 형식에_맞는_출력은_답한다() {
        retrieved(doc(1));
        modelReturns(VALID);

        assertThat(ask().status()).isEqualTo(AnswerStatus.ANSWERED);
    }

    static Stream<String> malformed() {
        String evidence = VALID_EVIDENCE;
        String valid = VALID;
        String question = "\"questionTarget\":[\"보관함\"]";
        String target = "\"evidenceTarget\":[\"보관함\"]";
        return Stream.of(
                valid.replace(question + ",", ""),
                valid.replace("," + target, ""),
                valid.replace(question, "\"questionTarget\":null"),
                valid.replace(question, "\"questionTarget\":\"보관함\""),
                valid.replace(question, "\"questionTarget\":[1]"),
                valid.replace(question, "\"questionTarget\":[\"보관함\",null]"),
                valid.replace(target, "\"evidenceTarget\":{}"),
                valid.replace(target, "\"evidenceTarget\":[[\"보관함\"]]"),
                valid.replace("\"answer\":\"신청\"}", "\"answer\":\"신청\",\"note\":\"\"}"),
                valid.replace("\"ANSWERED\"", "\"NEEDS_CONFIRMATION\""),
                "",
                "null",
                "[]",
                "답은 3일입니다.",
                valid.substring(0, valid.length() - 1),
                valid + " 덧붙인 글",
                valid + valid,
                valid.replace("\"ANSWERED\"", "\"answered\""),
                valid.replace("\"ANSWERED\"", "\"MAYBE\""),
                valid.replace("\"result\":\"ANSWERED\",", ""),
                valid.replace("\"evidence\":" + evidence + ",", ""),
                valid.replace("\"candidates\":[],", ""),
                valid.replace(",\"answer\":\"신청\"", ""),
                valid.replace("\"answer\":\"신청\"", "\"answer\":null"),
                valid.replace("\"answer\":\"신청\"", "\"answer\":3"),
                valid.replace("\"candidates\":[]", "\"candidates\":null"),
                valid.replace("\"candidates\":[]", "\"candidates\":[1]"),
                valid.replace(evidence, "{}"),
                valid.replace(evidence, "[null]"),
                valid.replace(evidence, "[\"S1\"]"),
                valid.replace("\"sourceId\":\"S1\",", ""),
                valid.replace(",\"quote\":\"" + CONTENT + "\"", ""),
                valid.replace("\"sourceId\":\"S1\"", "\"sourceId\":1"));
    }

    @ParameterizedTest
    @MethodSource("malformed")
    void 형식에_맞지_않는_출력은_유보한다(String modelOutput) {
        retrieved(doc(1));
        modelReturns(modelOutput);

        assertNoEvidence(ask());

        verifyModelCalledOnce();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\n"})
    void 답이_비어_있으면_유보한다(String answer) {
        retrieved(doc(1));
        modelReturns(answered(answer, evidence("S1", CONTENT)));

        assertNoEvidence(ask());
    }

    @Test
    void 근거가_없는_답은_유보한다() {
        retrieved(doc(1));
        modelReturns(output("ANSWERED", List.of(), List.of(), "신청하면 됩니다."));

        assertNoEvidence(ask());
    }

    // ---- 출처와 근거 문장 ----

    @ParameterizedTest
    @ValueSource(strings = {"S9", "S0", "s1", "[S1]", "1", ""})
    void 올바른_출처에_준_적_없는_ID가_섞이면_답_전체를_버린다(String sourceId) {
        retrieved(doc(1));
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT), evidence(sourceId, CONTENT)));

        assertNoEvidence(ask());

        verifyModelCalledOnce();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "보관함은 사용 3일 전까지 반납한다.", // 원문과 다른 글
            "원문에 없는 문장",
            SECOND, // 다른 청크의 문장
            "",
            "  \n "})
    void 올바른_출처에_원문에_없는_근거가_섞이면_답_전체를_버린다(String quote) {
        retrieved(doc(1), doc(2, SECOND));
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT), evidence("S1", quote)));

        assertNoEvidence(ask());
    }

    @Test
    void 제목에만_있는_문장은_근거가_아니다() {
        retrieved(chunk(1, 1).title("보관함 신청 안내").content(CONTENT).manual().build());
        modelReturns(answered("3일 전까지입니다.", evidence("S1", "보관함 신청 안내")));

        assertNoEvidence(ask());
    }

    @Test
    void 공백_차이는_허용하고_원문에서_잘라_낸_글을_돌려준다() {
        retrieved(doc(1, "보관함은  사용 3일\n전까지 신청한다. 끝."));
        modelReturns(answered("3일 전까지입니다.", evidence("S1", " 사용 3 일 전까지신청한다. ")));

        assertThat(ask().citations().getFirst().quotes()).containsExactly("사용 3일\n전까지 신청한다.");
    }

    @Test
    void 원문에서_같은_글이_되는_근거는_한_번만_담는다() {
        retrieved(doc(1));
        modelReturns(answered("3일 전까지입니다.", evidence("S1", "사용 3일 전까지"), evidence("S1", "사용 3 일전까지")));

        assertThat(ask().citations().getFirst().quotes()).containsExactly("사용 3일 전까지");
    }

    // ---- 숫자 ----

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "요금은 1,000원이다.      | 요금은 1000원입니다.",
            "요금은 1000원이다.       | 요금은 1,000원입니다.",
            "기간은 3일이다.          | 기간은 03일입니다.",
            "기간은 03일이다.         | 기간은 3일입니다.",
            "마감은 2026-01-05이다.   | 마감은 2026년 1월 5일입니다.",
            "마감은 2026.01.05이다.   | 마감은 2026년 1월 5일입니다.",
            "마감은 2026년 1월 5일이다. | 마감은 2026-01-05입니다.",
            "비율은 1.5배이다.        | 비율은 1.5배입니다.",
            "한도는 10만원이다.       | 한도는 10만원입니다.",
            "수량은 １２개이다.        | 수량은 12개입니다.",
            "수량은 12개이다.         | 수량은 １２개입니다."})
    void 인용한_청크에_있는_숫자는_통과한다(String content, String answer) {
        // 질문의 이름 낱말 '신청'이 청크에 있어야 용어 비교를 지나 숫자 검사의 결과가 보인다
        retrieved(chunk(1, 1).title("보관함 신청").content(content).manual().build());
        modelReturns(answered(answer, evidence("S1", content)));

        assertThat(ask().status()).isEqualTo(AnswerStatus.ANSWERED);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2012년에 시작한다.       | 수량은 12개입니다.",
            "수량은 120개이다.        | 수량은 12개입니다.",
            "수량은 12개이다.         | 수량은 120개입니다.",
            "비율은 1.5배이다.        | 비율은 5배입니다.",
            "비율은 1.5배이다.        | 비율은 1배입니다.",
            "비율은 15배이다.         | 비율은 1.5배입니다.",
            "요금은 1,000원이다.      | 요금은 1원입니다.",
            "한도는 100,000원이다.    | 한도는 10만원입니다.",
            "한도는 10만원이다.       | 한도는 100,000원입니다.",
            "마감은 2026-01-05이다.   | 마감은 2026년 1월 6일입니다.",
            "수량은 12개이다.         | 수량은 １３개입니다.",
            "수량은 12개이다.         | 수량은 12개이고 추가는 2개입니다."})
    void 인용한_청크에_없는_숫자가_있으면_유보한다(String content, String answer) {
        retrieved(doc(1, content));
        modelReturns(answered(answer, evidence("S1", content)));

        assertNoEvidence(ask());
    }

    @Test
    void 인용하지_않은_청크에만_있는_숫자는_근거가_아니다() {
        retrieved(doc(1), doc(2, "반납은 7일 안이다."));
        modelReturns(answered("7일입니다.", evidence("S1", CONTENT)));

        assertNoEvidence(ask());
    }

    @Test
    void 인용한_청크의_제목과_조항_번호의_숫자는_근거다() {
        retrieved(detailed(chunk(1, 1).title("2호 보관함").content(CONTENT).manual().build(), List.of(), "제25조", null));
        modelReturns(answered("제25조에 따라 2호 보관함은 3일 전까지입니다.", evidence("S1", CONTENT)));

        assertThat(ask().status()).isEqualTo(AnswerStatus.ANSWERED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"9관에서 신청합니다.", "2025년부터입니다."})
    void 상위_분류와_시행일에만_있는_숫자는_근거가_아니다(String answer) {
        retrieved(detailed(doc(1), List.of("9관"), null, LocalDate.of(2025, 1, 1)));
        modelReturns(answered(answer, evidence("S1", CONTENT)));

        assertNoEvidence(ask());
    }

    // ---- 출처 표시 ----

    @Test
    void 답의_출처_표시는_지우고_숫자를_검사한다() {
        retrieved(doc(1), doc(2, SECOND));
        modelReturns(answered("3일 전까지입니다 [S2].", evidence("S1", CONTENT)));

        ChatAnswerResponse response = ask();

        assertThat(response.status()).isEqualTo(AnswerStatus.ANSWERED);
        assertThat(response.answer()).startsWith("3일 전까지입니다").doesNotContain("[", "S2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[S1]", " [S1] [S2] "})
    void 출처_표시를_지우고_남는_글이_없으면_유보한다(String answer) {
        retrieved(doc(1), doc(2, SECOND));
        modelReturns(answered(answer, evidence("S1", CONTENT)));

        assertNoEvidence(ask());
    }

    // ---- 상충 ----

    @Test
    void 서로_다른_두_청크의_근거가_통과하면_상충이고_답_글은_쓰지_않는다() {
        retrieved(doc(1), doc(2, SECOND));
        modelReturns(output("CONFLICT", List.of(evidence("S1", CONTENT), evidence("S2", SECOND)), List.of(),
                "99일이 맞습니다."));

        ChatAnswerResponse response = ask();

        assertThat(response.status()).isEqualTo(AnswerStatus.CONFLICT);
        assertThat(response.answer()).isNull();
        assertThat(response.citations()).extracting(ChatAnswerResponse.Citation::id)
                .containsExactlyInAnyOrder("S1", "S2");
        assertThat(response.choices()).isEmpty();
        verifyModelCalledOnce();
    }

    @Test
    void 한_청크의_근거만_있는_상충은_유보한다() {
        retrieved(doc(1), doc(2, SECOND));
        modelReturns(conflict(evidence("S1", "보관함은"), evidence("S1", "신청한다.")));

        assertNoEvidence(ask());
    }

    @Test
    void 상충의_근거_하나가_틀리면_유보한다() {
        retrieved(doc(1), doc(2, SECOND), doc(3));
        modelReturns(conflict(evidence("S1", CONTENT), evidence("S2", SECOND), evidence("S3", "없는 문장")));

        assertNoEvidence(ask());
    }
}
