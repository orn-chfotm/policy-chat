package com.easypolicy.chat.service;

import static com.easypolicy.chat.service.AnswerTestSupport.detailed;
import static com.easypolicy.search.SearchFixtures.chunk;
import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.chat.service.TermComparator.Comparison;
import com.easypolicy.chat.service.TermComparator.Outcome;
import com.easypolicy.search.port.ChunkDocument;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/** 용어 비교(D-38). 규정과 질문은 지어낸 내용이다. */
class TermComparatorTest {

    // ---- 옆 항목, 비슷한 이름, 언급 없는 대상. 모델이 대상을 넓게 적어도 확인한다 ----

    static Stream<Arguments> broadTargets() {
        return Stream.of(
                Arguments.of("주말 안내데스크 근무를 하면 수당으로 얼마를 받나요?", "순찰 수당", "토요일 순찰은 20,000원이다.",
                        "수당"),
                Arguments.of("장기 파견자에게 지급하는 교통비는 얼마인가요?", "단기 출장 교통비",
                        "단기 출장 교통비는 1일 10,000원이다.", "교통비"),
                Arguments.of("동호회 뒤풀이의 간식값은 동호회비로 처리할 수 있나요?", "동호회비",
                        "동호회비는 1인당 10,000원까지 인정한다.", "동호회비"));
    }

    @ParameterizedTest
    @MethodSource("broadTargets")
    void 대상을_넓게_적어도_질문의_이름_낱말이_근거에_없으면_확인한다(String question, String title, String content,
            String target) {
        Comparison result = compare(question, List.of(target), List.of(target), doc(1, title, content));

        assertThat(result.outcome()).isEqualTo(Outcome.DIFFERENT);
        assertThat(result.documentTerms()).containsExactly(target);
    }

    @Test
    void 근거의_대상이_질문에_없으면_확인한다() {
        Comparison result = compare("식비는 얼마인가요?", List.of("식비"), List.of("해외출장 식비"),
                doc(1, "해외출장 식비", "해외출장 식비는 1일 5,000원이다."));

        assertThat(result.outcome()).isEqualTo(Outcome.DIFFERENT);
        assertThat(result.documentTerms()).containsExactly("해외출장 식비");
    }

    // ---- 낱말이 "있다"의 뜻 ----

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            // 질문과 청크의 띄어쓰기가 달라도 모델이 적은 대상은 같은 용어다
            "자전거 거치대는 어디에서 신청하나요? | 자전거 거치대 | 자전거 거치대는 총무팀에 신청한다. | 자전거거치대 | 자전거 거치대",
            "자전거거치대는 어디에서 신청하나요?  | 자전거 거치대 | 자전거 거치대는 총무팀에 신청한다. | 자전거거치대 | 자전거 거치대",
            "열람실은 언제 여나요?            | 시설 안내    | 열람실에서는 9시부터 공부할 수 있다.  | 열람실     | 열람실",
            "열람실에서는 무엇을 하나요?        | 열람실      | (열람실) 자료를 본다.            | 열람실     | 열람실"
    })
    void 띄어쓰기와_조사_차이는_같은_용어다(String question, String title, String content, String questionTarget,
            String evidenceTarget) {
        Comparison result = compare(question, List.of(questionTarget), List.of(evidenceTarget),
                doc(1, title, content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
        assertThat(result.documentTerms()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "휴일에는 출입할 수 있나요? | 출입 안내    | 공휴일에는 출입할 수 있다.      | 휴일 | 출입",
            "식비는 얼마인가요?        | 해외출장식비 | 해외출장식비는 1일 5,000원이다. | 식비 | 해외출장식비",
            "공휴일에는 출입할 수 있나요? | 출입 안내   | 휴일에는 출입할 수 있다.        | 공휴일 | 출입"
    })
    void 한쪽을_포함하기만_하는_낱말은_다른_용어다(String question, String title, String content,
            String questionTarget, String evidenceTarget) {
        Comparison result = compare(question, List.of(questionTarget), List.of(evidenceTarget),
                doc(1, title, content));

        assertThat(result.outcome()).isEqualTo(Outcome.DIFFERENT);
    }

    // ---- 띄어 쓴 질문의 이름 낱말은 붙여 쓴 문서에도 있다 ----

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "자전거 거치대 | 자전거 거치대 | 자전거거치대는 총무팀에 신청한다.",
            "총무팀       | 총무팀       | 자전거거치대는 총무팀에 신청한다."
    })
    void 질문은_띄어_쓰고_문서는_붙여_쓴_이름_낱말은_같은_용어다(String questionTarget, String evidenceTarget,
            String content) {
        Comparison result = compare("총무팀에 자전거 거치대는 언제 신청하나요?", List.of(questionTarget),
                List.of(evidenceTarget), doc(1, "시설", content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @Test
    void 붙인_글이_문서_낱말의_일부이면_다른_용어다() {
        Comparison result = compare("총무팀에 자전거 거치대는 언제 신청하나요?", List.of("총무팀"), List.of("총무팀"),
                doc(1, "시설", "공용자전거거치대는 총무팀에 신청한다."));

        assertThat(result.outcome()).isEqualTo(Outcome.DIFFERENT);
    }

    // ---- 낱말은 문장 끝, 쉼표, 줄바꿈, 표의 칸, 항목의 경계를 넘어 붙이지 않는다 ----

    static Stream<Arguments> separatedChunks() {
        return Stream.of(
                Arguments.of("마침표", doc(1, "창고", "남는 것은 화분. 받침은 안에 둔다.")),
                Arguments.of("물음표", doc(1, "창고", "남는 것은 화분? 받침은 안에 둔다.")),
                Arguments.of("느낌표", doc(1, "창고", "남는 것은 화분! 받침은 안에 둔다.")),
                Arguments.of("쉼표", doc(1, "창고", "화분, 받침은 안에 둔다.")),
                Arguments.of("줄바꿈", doc(1, "창고", "남는 것은 화분\n받침은 안에 둔다.")),
                Arguments.of("표의 칸", doc(1, "창고", "| 화분 | 받침 |")),
                Arguments.of("제목과 본문", doc(1, "화분", "받침은 창고에 둔다.")),
                Arguments.of("상위 분류의 원소",
                        detailed(doc(1, "창고", "안에 둔다."), List.of("화분", "받침"), null, null)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("separatedChunks")
    void 청크에서_경계를_사이에_둔_낱말은_붙이지_않는다(String boundary, ChunkDocument chunk) {
        Comparison result = compare("화분받침은 어디에 두나요?", List.of("화분받침"), List.of("화분받침"), chunk);

        assertThat(result.outcome()).isEqualTo(Outcome.INVALID);
    }

    @Test
    void 청크에서_공백만_사이에_둔_낱말은_붙인다() {
        Comparison result = compare("화분받침은 어디에 두나요?", List.of("화분받침"), List.of("화분받침"),
                doc(1, "창고", "남는 것은 화분 받침은 안에 둔다."));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @Test
    void 질문에서_쉼표를_사이에_둔_낱말은_붙인_대상이_아니다() {
        Comparison result = compare("화분, 받침은 어디에 두나요?", List.of("화분받침"), List.of("화분받침"),
                doc(1, "창고", "화분받침은 안에 둔다."));

        assertThat(result.outcome()).isEqualTo(Outcome.INVALID);
    }

    @Test
    void 질문에서_쉼표를_사이에_둔_이름_낱말은_붙이지_않는다() {
        Comparison result = compare("총무팀에 화분, 받침은 언제 신청하나요?", List.of("총무팀"), List.of("총무팀"),
                doc(1, "창고", "화분받침은 총무팀에 신청한다."));

        assertThat(result.outcome()).isEqualTo(Outcome.DIFFERENT);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "10000원권은 어디에서 사나요?     | 10000원권     | 10,000원권은 총무팀에서 판다.",
            "10,000원권은 어디에서 사나요?    | 10,000원권    | 10,000원권은 총무팀에서 판다.",
            "3.5톤 화물차는 어디에 신청하나요? | 3.5톤 화물차 | 3.5톤 화물차는 총무팀에 신청한다."
    })
    void 숫자_사이의_쉼표와_점은_경계가_아니다(String question, String target, String content) {
        Comparison result = compare(question, List.of(target), List.of(target), doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    // ---- 용어가 같은 질문은 그대로 답한다 ----

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "보관함은 언제까지 신청하나요?          | 보관함      | 보관함은 사용 3일 전까지 신청한다.      | 보관함",
            "회의실 예약은 며칠 전에 해야 하나요?     | 회의실 예약  | 회의실 예약은 3일 전에 한다.           | 회의실 예약",
            "하루 간식비는 얼마까지인가요?           | 간식비      | 간식비는 1일 3,000원까지다.           | 간식비",
            "휴게실은 몇 시부터 몇 시까지 이용할 수 있나요? | 휴게실   | 휴게실은 9시부터 18시까지 이용한다.     | 휴게실",
            "사물함 이용료는 한 달에 얼마인가요?       | 사물함 이용료 | 사물함 이용료는 한 달에 5,000원이다.    | 사물함 이용료",
            "우산을 빌리려면 어디에 신청하나요?        | 우산 대여    | 우산은 총무팀에 신청하여 빌린다.        | 우산",
            "게시판에 있는 안내문은 누가 관리하나요?    | 게시판      | 게시판의 안내문은 총무팀이 관리한다.      | 안내문"
    })
    void 묻는_말_단위_활용_일반_낱말_때문에_확인하지_않는다(String question, String title, String content,
            String target) {
        Comparison result = compare(question, List.of(target), List.of(target), doc(1, title, content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @Test
    void 상위_분류와_조항_번호도_청크의_글이다() {
        ChunkDocument laundry = detailed(doc(1, "세탁실", "9시에 연다."), List.of("생활관"), "제4조", null);

        Comparison result = compare("생활관 제4조의 세탁실은 언제 여나요?", List.of("생활관", "제4조", "세탁실"),
                List.of("생활관", "세탁실"), laundry);

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    // ---- 이름 낱말과 질문의 대상은 청크 하나에 모두 있어야 한다 ----

    @Test
    void 이름_낱말이_두_청크에_나뉘어_있으면_확인한다() {
        ChunkDocument greenhouse = doc(1, "온실", "온실은 9시에 연다.");
        ChunkDocument can = doc(2, "물뿌리개", "물뿌리개는 창고에 둔다.");

        Comparison result = compare("온실의 물뿌리개는 어디에 두나요?", List.of("물뿌리개"), List.of("물뿌리개"),
                greenhouse, can);

        assertThat(result.outcome()).isEqualTo(Outcome.DIFFERENT);
    }

    @Test
    void 인용한_청크_하나에_모두_있으면_다른_청크가_함께_있어도_답한다() {
        ChunkDocument greenhouse = doc(1, "온실", "온실은 9시에 연다.");
        ChunkDocument can = doc(2, "온실", "온실 물뿌리개는 창고에 둔다.");

        Comparison result = compare("온실의 물뿌리개는 어디에 두나요?", List.of("물뿌리개"), List.of("물뿌리개"),
                greenhouse, can);

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @Test
    void 조사가_없어_이름_낱말이_없으면_모델이_적은_대상으로_비교한다() {
        ChunkDocument greenhouse = doc(1, "온실", "9시에 연다.");
        ChunkDocument can = doc(2, "물뿌리개", "창고에 둔다.");

        assertThat(compare("온실 물뿌리개 위치", List.of("온실", "물뿌리개"), List.of("물뿌리개"), greenhouse, can)
                .outcome()).isEqualTo(Outcome.DIFFERENT);
        assertThat(compare("온실 물뿌리개 위치", List.of("물뿌리개"), List.of("물뿌리개"), greenhouse, can)
                .outcome()).isEqualTo(Outcome.SAME);
    }

    @Test
    void 근거의_대상은_원소마다_어느_한_인용_청크에_있으면_된다() {
        Comparison result = compare("보관함 화분 위치", List.of("보관함"), List.of("보관함", "화분"),
                doc(1, "보관함", "창가에 있다."), doc(2, "화분", "창가에 둔다."));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    // ---- 1단계: 모델이 적은 대상의 형식과 원문 ----

    static Stream<Arguments> invalidTargets() {
        return Stream.of(
                Arguments.of(List.of(), List.of("보관함")),
                Arguments.of(List.of("보관함"), List.of()),
                Arguments.of(List.of("보관함", ""), List.of("보관함")),
                Arguments.of(List.of("  "), List.of("보관함")),
                Arguments.of(List.of("?"), List.of("보관함")),
                Arguments.of(List.of("보관함"), List.of("보관함", " ")),
                Arguments.of(List.of("보관함", "우산"), List.of("보관함")),
                Arguments.of(List.of("보관함"), List.of("보관함", "우산")),
                Arguments.of(List.of("보관"), List.of("보관함")),
                Arguments.of(List.of("보관함"), List.of("보관")));
    }

    @ParameterizedTest
    @MethodSource("invalidTargets")
    void 대상이_비었거나_원문에_없으면_유보한다(List<String> questionTarget, List<String> evidenceTarget) {
        Comparison result = compare("보관함은 언제까지 신청하나요?", questionTarget, evidenceTarget,
                doc(1, "보관함", "보관함은 사용 3일 전까지 신청한다."));

        assertThat(result.outcome()).isEqualTo(Outcome.INVALID);
        assertThat(result.documentTerms()).isEmpty();
    }

    // ---- 되묻기에서 고른 청크 ----

    @Test
    void 고른_청크의_상위_분류_제목_조항_번호는_질문에_있는_것으로_본다() {
        ChunkDocument chosen = detailed(doc(1, "보관함", "사용 3일 전까지 신청한다."), List.of("생활관"), "제4조", null);
        List<String> targets = List.of("생활관", "보관함", "제4조");

        assertThat(TermComparator.compare("언제까지 신청해야 하나요?", targets, targets, List.of(chosen), chosen)
                .outcome()).isEqualTo(Outcome.SAME);
        assertThat(compare("언제까지 신청해야 하나요?", targets, targets, chosen).outcome()).isEqualTo(Outcome.INVALID);
    }

    @Test
    void 고른_청크의_본문은_질문에_있는_것으로_보지_않는다() {
        ChunkDocument chosen = doc(1, "보관함", "반납은 당일에 한다.");

        Comparison result = TermComparator.compare("언제까지 해야 하나요?", List.of("반납"), List.of("반납"),
                List.of(chosen), chosen);

        assertThat(result.outcome()).isEqualTo(Outcome.INVALID);
    }

    @Test
    void 고른_청크가_있어도_질문의_이름_낱말이_다르면_확인_대상이다() {
        ChunkDocument chosen = doc(1, "보관함", "보관함은 사용 3일 전까지 신청한다.");

        Comparison result = TermComparator.compare("게스트 사물함은 언제까지 신청하나요?", List.of("보관함"),
                List.of("보관함"), List.of(chosen), chosen);

        assertThat(result.outcome()).isEqualTo(Outcome.DIFFERENT);
    }

    // ---- 안내에 쓸 문서의 용어 ----

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "순찰수당   | 순찰 수당",
            "순찰조     | 순찰조",
            "야간순찰조  | 야간 순찰조"
    })
    void 용어는_인용한_청크_원문에서_잘라_낸다(String modelTarget, String expected) {
        Comparison result = compare("안내데스크는 언제 여나요?", List.of("안내데스크"), List.of(modelTarget),
                doc(1, "순찰 수당", "야간 순찰조는 2인이다."), doc(2, "안내데스크", "9시에 연다."));

        assertThat(result.outcome()).isEqualTo(Outcome.DIFFERENT);
        assertThat(result.documentTerms()).containsExactly(expected);
    }

    @Test
    void 같은_글이_되는_용어는_한_번만_담고_여러_용어는_순서를_지킨다() {
        Comparison result = compare("안내데스크는 언제 여나요?", List.of("안내데스크"),
                List.of("순찰수당", "순찰 수당", "야간순찰조"), doc(1, "순찰 수당", "야간 순찰조는 2인이다."),
                doc(2, "안내데스크", "9시에 연다."));

        assertThat(result.documentTerms()).containsExactly("순찰 수당", "야간 순찰조");
    }

    private static Comparison compare(String question, List<String> questionTarget, List<String> evidenceTarget,
            ChunkDocument... cited) {
        return TermComparator.compare(question, questionTarget, evidenceTarget, List.of(cited), null);
    }

    private static ChunkDocument doc(long chunkId, String title, String content) {
        return chunk(1, chunkId).title(title).content(content).manual().build();
    }
}
