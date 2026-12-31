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
import org.junit.jupiter.params.provider.ValueSource;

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

        assertThat(result.outcome()).isEqualTo(Outcome.NOT_FOUND);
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

        assertThat(result.outcome()).isEqualTo(Outcome.NOT_FOUND);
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

    // ---- 한 글자 제외 낱말에 다른 조사가 붙은 모양의 명사는 이름 낱말이다 ----

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "안과 | 사내 검진에서 안과 진료비는 얼마인가요?   | 진료비 | 사내 검진에서 진료비는 30,000원까지 지원한다.",
            "전과 | 직원의 전과 기록은 누가 보관하나요?       | 기록   | 직원의 기록은 총무팀이 보관한다.",
            "수도 | 기숙사의 수도 요금은 얼마인가요?          | 요금   | 기숙사의 요금은 20,000원이다.",
            "시도 | 신규 사업의 시도 횟수는 몇 번인가요?      | 횟수   | 신규 사업의 횟수는 2회다.",
            "수가 | 진찰 수가 기준은 어디에서 확인하나요?     | 기준   | 진찰 기준은 총무팀에서 확인한다.",
            "수의 | 비품은 수의 계약으로 살 수 있나요?        | 비품   | 비품은 계약으로 산다."
    })
    void 한_글자_제외_낱말과_겹쳐_보이는_명사가_근거에_없으면_확인한다(String word, String question, String target,
            String content) {
        assertConfirmsOnlyBecauseOf(word, question, target, content);
    }

    // 조사를 뗀 형태가 한 글자 제외 낱말이면 그 형태로는 청크에서 찾지 않는다
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "수도 | 기숙사의 수도 요금은 얼마인가요?        | 요금   | 기숙사의 요금은 바꿀 수 있다.",
            "전과 | 직원의 전과 기록은 누가 보관하나요?     | 기록   | 직원의 기록은 3일 전까지 보관한다.",
            "안과 | 사내 검진에서 안과 진료비는 얼마인가요? | 진료비 | 사내 검진에서 진료비는 5일 안에 청구한다.",
            "시도 | 신규 사업의 시도 횟수는 몇 번인가요?    | 횟수   | 신규 사업의 횟수는 종료 시 정한다."
    })
    void 근거에_조사를_뗀_한_글자_형태만_있으면_확인한다(String word, String question, String target, String content) {
        assertConfirmsOnlyBecauseOf(word, question, target, content);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "수도 | 기숙사의 수도 요금은 얼마인가요?        | 요금   | 기숙사의 수도 요금은 바꿀 수 있다.",
            "전과 | 직원의 전과 기록은 누가 보관하나요?     | 기록   | 직원의 전과 기록은 3일 전까지 보관한다.",
            "안과 | 사내 검진에서 안과 진료비는 얼마인가요? | 진료비 | 사내 검진에서 안과 진료비는 5일 안에 청구한다.",
            "시도 | 신규 사업의 시도 횟수는 몇 번인가요?    | 횟수   | 신규 사업의 시도 횟수는 종료 시 정한다."
    })
    void 근거에_낱말_자체가_있으면_답한다(String word, String question, String target, String content) {
        Comparison result = compare(question, List.of(target), List.of(target), doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @Test
    void 제외_낱말이_아닌_한_글자_형태는_청크에서_찾는다() {
        String question = "회의의 차를 누가 준비하나요?";

        assertThat(compare(question, List.of("회의"), List.of("회의"), doc(1, "안내", "회의의 차 준비는 총무팀이 한다."))
                .outcome()).isEqualTo(Outcome.SAME);
        assertThat(compare(question, List.of("회의"), List.of("회의"), doc(1, "안내", "회의의 준비는 총무팀이 한다."))
                .outcome()).isEqualTo(Outcome.DIFFERENT);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "안에   | 창고 안에 화분을 둘 수 있나요?          | 화분 | 창고에 화분을 둔다.",
            "안에서 | 창고 안에서 화분은 누가 옮기나요?        | 화분 | 창고 화분은 총무팀이 옮긴다.",
            "전까지 | 반납 전까지 열쇠는 어디에 두나요?        | 열쇠 | 반납 열쇠는 총무팀에 둔다.",
            "전에는 | 퇴실 전에는 열쇠를 누가 보관하나요?      | 열쇠 | 퇴실 열쇠는 총무팀이 보관한다.",
            "후에   | 퇴실 후에 열쇠는 어디에 두나요?          | 열쇠 | 퇴실 열쇠는 총무팀에 둔다.",
            "후부터 | 퇴실 후부터 열쇠는 누가 보관하나요?      | 열쇠 | 퇴실 열쇠는 총무팀이 보관한다.",
            "달마다 | 사물함 점검은 달마다 누가 하나요?        | 점검 | 사물함 점검은 총무팀이 한다.",
            "때는   | 퇴실 때는 열쇠를 어디에 두나요?          | 열쇠 | 퇴실 열쇠는 총무팀에 둔다.",
            "때의   | 퇴실 때의 열쇠는 어디에 두나요?          | 열쇠 | 퇴실 열쇠는 총무팀에 둔다.",
            "것은   | 창고의 것은 누가 치우나요?              | 창고 | 창고는 총무팀이 치운다.",
            "것도   | 창고의 것도 누가 치우나요?              | 창고 | 창고는 총무팀이 치운다."
    })
    void 한_글자_제외_낱말이_시간과_장소_조사로_쓰이면_확인하지_않는다(String word, String question, String target,
            String content) {
        Comparison result = compare(question, List.of(target), List.of(target), doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    // ---- 무엇의 값인지를 묻는 일반 낱말과 동사 활용 ----

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "금액은   | 경조금의 금액은 얼마인가요?            | 경조금 | 경조금은 50,000원이다.",
            "날짜는   | 급여의 날짜는 언제인가요?              | 급여   | 급여는 25일에 지급한다.",
            "기간은   | 수습의 기간은 얼마나 되나요?           | 수습   | 수습은 3개월이다.",
            "기한은   | 정산의 기한은 며칠인가요?              | 정산   | 정산은 5일 안에 한다.",
            "지급하는 | 회사가 지급하는 식대는 얼마인가요?      | 식대   | 회사의 식대는 8,000원이다.",
            "지원받는 | 신입이 지원받는 교재는 무엇인가요?      | 교재   | 신입 교재는 총무팀이 준다."
    })
    void 값을_묻는_일반_낱말과_동사_활용_때문에_확인하지_않는다(String word, String question, String target,
            String content) {
        // 그 낱말을 뺀 질문은 답한다. 결과를 가르는 것은 그 낱말뿐이다
        assertThat(compare(question.replace(word + " ", ""), List.of(target), List.of(target),
                doc(1, "안내", content)).outcome()).isEqualTo(Outcome.SAME);

        Comparison result = compare(question, List.of(target), List.of(target), doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "상한은   | 숙박비의 상한은 얼마인가요?           | 숙박비 | 숙박비는 60,000원이다.",
            "비용은   | 교육의 비용은 누가 내나요?            | 교육   | 교육은 총무팀이 연다.",
            "밖에서   | 근무지 밖에서 식대는 지급되나요?       | 식대   | 근무지 식대는 지급한다.",
            "서면으로 | 휴가의 신청은 서면으로 해야 하나요?    | 신청   | 휴가의 신청은 총무팀에 한다.",
            "차       | 회의의 차 준비는 누가 하나요?         | 준비   | 회의 준비는 총무팀이 한다."
    })
    void 실제로_다른_용어일_수_있는_낱말이_근거에_없으면_확인한다(String word, String question, String target,
            String content) {
        assertConfirmsOnlyBecauseOf(word, question, target, content);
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

    // ---- 1단계: 모델이 적은 대상의 형식. 2단계: 원문 ----

    static Stream<Arguments> invalidTargets() {
        return Stream.of(
                Arguments.of(List.of(), List.of("보관함")),
                Arguments.of(List.of("보관함"), List.of()),
                Arguments.of(List.of("보관함", ""), List.of("보관함")),
                Arguments.of(List.of("  "), List.of("보관함")),
                Arguments.of(List.of("?"), List.of("보관함")),
                Arguments.of(List.of("보관함"), List.of("보관함", " ")),
                // 원문에 없는 값이 함께 있어도 빈 값이 먼저다
                Arguments.of(List.of("우산", ""), List.of("보관함")),
                Arguments.of(List.of("우산"), List.of("보관함", " ")),
                Arguments.of(List.of("?"), List.of("우산")),
                Arguments.of(List.of("우산"), List.of()),
                Arguments.of(List.of(), List.of("우산")));
    }

    @ParameterizedTest
    @MethodSource("invalidTargets")
    void 대상이_비었거나_빈_값이_있으면_유보한다(List<String> questionTarget, List<String> evidenceTarget) {
        Comparison result = compare("보관함은 언제까지 신청하나요?", questionTarget, evidenceTarget,
                doc(1, "보관함", "보관함은 사용 3일 전까지 신청한다."));

        assertThat(result.outcome()).isEqualTo(Outcome.INVALID);
        assertThat(result.documentTerms()).isEmpty();
    }

    static Stream<Arguments> missingTargets() {
        return Stream.of(
                Arguments.of(List.of("보관함", "우산"), List.of("보관함")),
                Arguments.of(List.of("보관함"), List.of("보관함", "우산")),
                Arguments.of(List.of("보관"), List.of("보관함")),
                Arguments.of(List.of("보관함"), List.of("보관")));
    }

    @ParameterizedTest
    @MethodSource("missingTargets")
    void 대상이_원문에_없으면_찾지_못한_것이다(List<String> questionTarget, List<String> evidenceTarget) {
        Comparison result = compare("보관함은 언제까지 신청하나요?", questionTarget, evidenceTarget,
                doc(1, "보관함", "보관함은 사용 3일 전까지 신청한다."));

        assertThat(result.outcome()).isEqualTo(Outcome.NOT_FOUND);
        assertThat(result.documentTerms()).isEmpty();
    }

    // ---- 하다·되다·받다를 뗀 명사 ----

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "신청해야 | 식권은 언제까지 신청해야 하나요? | 신청 | 식권은 매월 5일까지 신청 가능.",
            "신청하면 | 식권을 신청하면 언제 나오나요?   | 신청 | 식권은 신청 다음 날 나온다.",
            "교환받나요 | 식권은 어디에서 교환받나요?     | 교환 | 식권 교환 장소는 매점이다.",
            "환불되나요 | 식권은 어떻게 환불되나요?       | 환불 | 식권 환불 창구는 총무팀이다."
    })
    void 질문의_활용을_뗀_명사는_같은_낱말이다(String word, String question, String target, String content) {
        Comparison result = compare(question, List.of(target), List.of(target), doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "교환받는 | 식권은 매점에서 교환받는다.",
            "교환하여 | 식권은 매점에서 교환하여 쓴다.",
            "교환되는 | 식권은 매점에서 교환되는 물품이다."
    })
    void 청크의_활용을_뗀_명사도_같은_낱말이다(String word, String content) {
        Comparison result = compare("식권 교환은 어디에서 하나요?", List.of("교환"), List.of("교환"),
                doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @Test
    void 안내의_용어는_활용을_떼고_원문에서_잘라_낸다() {
        Comparison result = compare("식권은 언제 쓰나요?", List.of("식권"), List.of("환불"),
                doc(1, "안내", "식권은 환불되는 경우가 있다."));

        assertThat(result.outcome()).isEqualTo(Outcome.DIFFERENT);
        assertThat(result.documentTerms()).containsExactly("환불");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "질문 | 표를 구하려면 어디로 가나요? | 구 | 표는 구 매점에 있다.",
            "청크 | 표는 구 매점에 있나요?       | 구 | 표를 구하려면 매점에 간다."
    })
    void 앞에_한_글자만_남으면_하다를_떼지_않는다(String side, String question, String target, String content) {
        Comparison result = compare(question, List.of(target), List.of(target), doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.NOT_FOUND);
    }

    // ---- 하다·되다·받다가 붙은 낱말의 이름 낱말 ----

    @ParameterizedTest
    @ValueSource(strings = {
            "간식비를 가불받으려면 어디로 가나요?",
            "간식비를 가불 받으려면 어디로 가나요?",
            "간식비를 가불하려면 어디로 가나요?"
    })
    void 하다_되다_받다가_붙은_명사가_근거에_없으면_확인한다(String question) {
        Comparison missing = compare(question, List.of("간식비"), List.of("간식비"),
                doc(1, "안내", "간식비는 총무팀에서 처리한다."));
        Comparison present = compare(question, List.of("간식비"), List.of("간식비"),
                doc(1, "안내", "간식비를 가불받는 곳은 총무팀이다."));

        assertThat(missing.outcome()).isEqualTo(Outcome.DIFFERENT);
        assertThat(missing.documentTerms()).containsExactly("간식비");
        assertThat(present.outcome()).isEqualTo(Outcome.SAME);
    }

    @Test
    void 하다가_붙은_낱말의_바로_앞_낱말도_이름_낱말이다() {
        String question = "식권을 모바일 결제하려면 어디로 가나요?";

        assertThat(compare(question, List.of("식권"), List.of("식권"), doc(1, "안내", "식권 결제 장소는 매점이다."))
                .outcome()).isEqualTo(Outcome.DIFFERENT);
        assertThat(compare(question, List.of("식권"), List.of("식권"),
                doc(1, "안내", "식권 모바일 결제 장소는 매점이다.")).outcome()).isEqualTo(Outcome.SAME);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "적용되는 | 출장에 적용되는 숙박비는 얼마인가요? | 숙박비 | 출장 숙박비는 60,000원이다.",
            "지하는   | 창고의 지하는 누가 치우나요?         | 창고   | 창고는 총무팀이 치운다."
    })
    void 그_밖의_명사와_조사로도_읽히는_낱말은_빼지_않는다(String word, String question, String target,
            String content) {
        assertConfirmsOnlyBecauseOf(word, question, target, content);
    }

    @Test
    void 이하는은_명사에_조사가_붙은_이름_낱말이다() {
        String question = "식대는 대리 이하는 얼마인가요?";

        assertThat(compare(question, List.of("식대"), List.of("식대"), doc(1, "안내", "대리의 식대는 8,000원이다."))
                .outcome()).isEqualTo(Outcome.DIFFERENT);
        assertThat(compare(question, List.of("식대"), List.of("식대"),
                doc(1, "안내", "대리 이하 식대는 8,000원이다.")).outcome()).isEqualTo(Outcome.SAME);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "인정되나요   | 야간 택시비는 인정되나요?           | 택시비 | 야간 택시비는 1회 8,000원까지다.",
            "지원받으려면 | 교재비를 지원받으려면 어디로 가나요? | 교재비 | 교재비는 총무팀에서 처리한다.",
            "지급되면     | 교재비가 지급되면 어디에서 보나요?   | 교재비 | 교재비는 총무팀에서 처리한다."
    })
    void 지급_지원_인정에_하다_되다_받다가_붙은_낱말은_뺀다(String word, String question, String target,
            String content) {
        Comparison result = compare(question, List.of(target), List.of(target), doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @Test
    void 지원에_조사가_붙으면_빼지_않는다() {
        assertConfirmsOnlyBecauseOf("지원은", "교재비의 지원은 누가 하나요?", "교재비", "교재비의 담당은 총무팀이다.");
    }

    // ---- 할·될·한·된 활용 ----

    @ParameterizedTest
    @ValueSource(strings = {
            "간식비를 가불할 수 있나요?",
            "간식비를 가불 할 수 있나요?",
            "간식비가 가불될 수 있나요?",
            "간식비를 가불한 뒤 어디로 가나요?",
            "간식비가 가불된 뒤 어디로 가나요?"
    })
    void 할_될_한_된이_붙은_명사가_근거에_없으면_확인한다(String question) {
        Comparison missing = compare(question, List.of("간식비"), List.of("간식비"),
                doc(1, "안내", "간식비는 총무팀에서 처리한다."));
        Comparison present = compare(question, List.of("간식비"), List.of("간식비"),
                doc(1, "안내", "간식비를 가불받는 곳은 총무팀이다."));

        assertThat(missing.outcome()).isEqualTo(Outcome.DIFFERENT);
        assertThat(missing.documentTerms()).containsExactly("간식비");
        assertThat(present.outcome()).isEqualTo(Outcome.SAME);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "교환할 | 식권은 매점에서 교환할 수 있다.",
            "교환한 | 교환한 식권은 매점에 있다.",
            "교환된 | 교환된 식권은 매점에 있다."
    })
    void 청크의_할_한_된_활용을_뗀_명사도_같은_낱말이다(String word, String content) {
        Comparison result = compare("식권 교환은 어디에서 하나요?", List.of("교환"), List.of("교환"),
                doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "질문 | 역할은 누가 정하나요?      | 역 | 역 앞에서 모인다.",
            "청크 | 역 근처에서 모이나요?      | 역 | 역할은 총무팀이 정한다.",
            "질문 | 기한은 누가 정하나요?      | 기 | 기 게양은 총무팀이 한다.",
            "청크 | 기 게양은 누가 하나요?     | 기 | 기한은 총무팀이 정한다."
    })
    void 앞에_한_글자만_남으면_한과_할을_떼지_않는다(String side, String question, String target, String content) {
        Comparison result = compare(question, List.of(target), List.of(target), doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.NOT_FOUND);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "지급할", "지급될", "지급한", "지급된",
            "지원할", "지원될", "지원한", "지원된",
            "인정할", "인정될", "인정한", "인정된"
    })
    void 지급_지원_인정에_할_될_한_된이_붙은_낱말은_뺀다(String word) {
        // 뒤 낱말에 조사가 있어 앞 낱말 규칙으로도 골라지는 자리다
        Comparison result = compare(word + " 교재비는 어디에서 보나요?", List.of("교재비"), List.of("교재비"),
                doc(1, "안내", "교재비는 총무팀에서 처리한다."));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "내야 | 신고서는 누구에게 내야 하나요? | 신고서 | 신고서는 총무팀에서 처리한다.",
            "가면 | 식권은 어디로 가면 되나요?     | 식권   | 식권은 총무팀에서 처리한다."
    })
    void 띄어_쓴_하나요_되나요_앞의_동사_활용은_고르지_않는다(String word, String question, String target,
            String content) {
        Comparison result = compare(question, List.of(target), List.of(target), doc(1, "안내", content));

        assertThat(result.outcome()).isEqualTo(Outcome.SAME);
    }

    // ---- 되묻기에서 고른 청크 ----

    @Test
    void 고른_청크의_상위_분류_제목_조항_번호는_질문에_있는_것으로_본다() {
        ChunkDocument chosen = detailed(doc(1, "보관함", "사용 3일 전까지 신청한다."), List.of("생활관"), "제4조", null);
        List<String> targets = List.of("생활관", "보관함", "제4조");

        assertThat(TermComparator.compare("언제까지 신청해야 하나요?", targets, targets, List.of(chosen), chosen)
                .outcome()).isEqualTo(Outcome.SAME);
        assertThat(compare("언제까지 신청해야 하나요?", targets, targets, chosen).outcome()).isEqualTo(Outcome.NOT_FOUND);
    }

    @Test
    void 고른_청크의_본문은_질문에_있는_것으로_보지_않는다() {
        ChunkDocument chosen = doc(1, "보관함", "반납은 당일에 한다.");

        Comparison result = TermComparator.compare("언제까지 해야 하나요?", List.of("반납"), List.of("반납"),
                List.of(chosen), chosen);

        assertThat(result.outcome()).isEqualTo(Outcome.NOT_FOUND);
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

    // word를 뺀 질문은 답하고, 넣은 질문은 확인한다. 결과를 가르는 것이 word뿐임을 함께 검사한다
    private static void assertConfirmsOnlyBecauseOf(String word, String question, String target, String content) {
        ChunkDocument chunk = doc(1, "안내", content);
        assertThat(compare(question.replace(word + " ", ""), List.of(target), List.of(target), chunk).outcome())
                .isEqualTo(Outcome.SAME);

        Comparison result = compare(question, List.of(target), List.of(target), chunk);

        assertThat(result.outcome()).isEqualTo(Outcome.DIFFERENT);
        assertThat(result.documentTerms()).containsExactly(target);
    }

    private static Comparison compare(String question, List<String> questionTarget, List<String> evidenceTarget,
            ChunkDocument... cited) {
        return TermComparator.compare(question, questionTarget, evidenceTarget, List.of(cited), null);
    }

    private static ChunkDocument doc(long chunkId, String title, String content) {
        return chunk(1, chunkId).title(title).content(content).manual().build();
    }
}
