package com.easypolicy.chat.service;

import static com.easypolicy.search.SearchFixtures.chunk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.easypolicy.chat.dto.AnswerStatus;
import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.search.port.ChunkDocument;
import java.util.Collection;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** 용어가 다를 때의 확인과, 되묻기 뒤의 원문 안내(D-38). */
class AnswerConfirmationTest extends AnswerTestSupport {

    private static final String PATROL_QUESTION = "주말 안내데스크 근무를 하면 수당으로 얼마를 받나요?";
    private static final String PATROL = "토요일 순찰은 20,000원이다.";
    private static final String GUEST_QUESTION = "게스트 사물함은 언제까지 신청하나요?";

    @Test
    void 용어가_다르면_모델의_답을_버리고_확인한다() {
        modelReturns(answeredAbout(List.of("수당"), List.of("순찰수당"), "20,000원입니다.", evidence("S1", PATROL)));

        ChatAnswerResponse response = ask(PATROL_QUESTION, patrol(1));

        assertThat(response.status()).isEqualTo(AnswerStatus.NEEDS_CONFIRMATION);
        assertThat(response.requestId()).isEqualTo(REQUEST_ID);
        assertThat(response.answer()).isNull();
        assertThat(response.message()).isEqualTo(
                "질문하신 용어와 문서의 용어가 다릅니다. 문서에 있는 내용은 '순찰 수당'입니다. 이 내용을 볼까요?");
        assertThat(response.citations()).isEmpty();
        assertThat(response.choices()).containsExactly(new ChatAnswerResponse.Choice(1L, 1L, "순찰 수당", true));
        verifyModelCalledOnce();
        verifyNoInteractions(postFileService);
    }

    @Test
    void 용어가_여러_개면_쉼표로_잇는다() {
        modelReturns(answeredAbout(List.of("수당"), List.of("순찰 수당", "토요일"), "20,000원입니다.",
                evidence("S1", PATROL)));

        assertThat(ask(PATROL_QUESTION, patrol(1)).message()).contains("'순찰 수당, 토요일'");
    }

    @Test
    void 확인의_선택지는_인용한_청크만_근거_순서가_앞선_4개다() {
        ChunkDocument[] chunks = LongStream.rangeClosed(1, 6).mapToObj(AnswerConfirmationTest::patrol)
                .toArray(ChunkDocument[]::new);
        modelReturns(answeredAbout(List.of("수당"), List.of("순찰 수당"), "20,000원입니다.",
                evidence("S6", PATROL), evidence("S5", PATROL), evidence("S4", PATROL), evidence("S3", PATROL),
                evidence("S2", PATROL)));

        List<ChatAnswerResponse.Choice> choices = ask(PATROL_QUESTION, chunks).choices();

        assertThat(choices).extracting(ChatAnswerResponse.Choice::chunkId).containsExactly(2L, 3L, 4L, 5L);
        assertThat(choices).extracting(ChatAnswerResponse.Choice::sourceOnly).containsOnly(true);
    }

    @Test
    void 질문의_대상이_질문에_없으면_확인하지_않고_유보한다() {
        modelReturns(answeredAbout(List.of("순찰"), List.of("순찰 수당"), "20,000원입니다.", evidence("S1", PATROL)));

        assertNoEvidence(ask(PATROL_QUESTION, patrol(1)));
    }

    @Test
    void 근거의_대상이_인용하지_않은_청크에만_있으면_유보한다() {
        modelReturns(answeredAbout(List.of("보관함"), List.of("화분"), "3일 전까지입니다.", evidence("S1", CONTENT)));

        assertNoEvidence(ask(QUESTION, doc(1), chunk(1, 2).title("화분").content("화분은 창가에 둔다.").manual().build()));
    }

    @Test
    void 기존_검사를_어기면_용어가_달라도_확인하지_않고_유보한다() {
        modelReturns(answeredAbout(List.of("수당"), List.of("순찰 수당"), "99,000원입니다.", evidence("S1", PATROL)));

        assertNoEvidence(ask(PATROL_QUESTION, patrol(1)));
    }

    @Test
    void 상충과_되묻기는_용어를_비교하지_않는다() {
        modelReturns(conflict(evidence("S1", PATROL), evidence("S2", PATROL)));
        assertThat(ask(PATROL_QUESTION, patrol(1), patrol(2)).status()).isEqualTo(AnswerStatus.CONFLICT);

        modelReturns(output(List.of("없는 낱말"), List.of(evidence("S1", PATROL), evidence("S2", PATROL)), List.of(),
                "CONFLICT", List.of(), ""));
        assertThat(ask(PATROL_QUESTION, patrol(1), patrol(2)).status()).isEqualTo(AnswerStatus.CONFLICT);

        modelReturns(clarification("S1", "S2"));
        ChatAnswerResponse clarification = ask(PATROL_QUESTION, patrol(1), patrol(2));
        assertThat(clarification.status()).isEqualTo(AnswerStatus.NEEDS_CLARIFICATION);
        assertThat(clarification.choices()).extracting(ChatAnswerResponse.Choice::sourceOnly).containsOnly(false);
    }

    @Test
    void 확인의_선택지도_응답_직전에_다시_확인한다() {
        modelReturns(answeredAbout(List.of("수당"), List.of("순찰 수당"), "20,000원입니다.", evidence("S1", PATROL)));
        when(retrievalService.isStillValid(any())).thenReturn(false);

        assertNoEvidence(ask(PATROL_QUESTION, patrol(1)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<ChunkDocument>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(retrievalService).isStillValid(captor.capture());
        assertThat(captor.getValue()).extracting(ChunkDocument::chunkId).containsExactly(1L);
    }

    // ---- 되묻기에서 고른 청크 ----

    @Test
    void 고른_청크의_제목은_질문에_있는_것으로_보고_답한다() {
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));

        ChatAnswerResponse response = askSelected("언제까지 신청해야 하나요?", doc(1));

        assertThat(response.status()).isEqualTo(AnswerStatus.ANSWERED);
        assertThat(response.answer()).isEqualTo("3일 전까지입니다.");
    }

    @Test
    void 고른_청크로도_용어가_다르면_다시_확인하지_않고_PDF_원문을_보인다() {
        String content = CONTENT + " 반납은 당일에 한다.";
        ChunkDocument pdf = chunk(1, 1).title("보관함").content(content).pdf(7, 2, 3).build();
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));

        ChatAnswerResponse response = askSelected(GUEST_QUESTION, pdf);

        assertOriginal(response);
        ChatAnswerResponse.Citation citation = response.citations().getFirst();
        assertThat(citation.quotes()).containsExactly(content);
        assertThat(citation.content()).isNull();
        assertThat(citation.files()).containsExactly(new ChatAnswerResponse.SourceFile(7L, "안내.pdf", 2, 3));
        verifyModelCalledOnce();
    }

    @Test
    void 관련_청크를_인용해도_원문은_고른_청크다() {
        ChunkDocument related = chunk(1, 2).title("화분").content("화분은 창가에 둔다.").manual().build();
        modelReturns(answeredAbout(List.of("보관함"), List.of("화분"), "창가입니다.", evidence("S2", "화분은 창가에 둔다.")));

        ChatAnswerResponse response = askSelected(GUEST_QUESTION, doc(1), related);

        assertOriginal(response);
        ChatAnswerResponse.Citation citation = response.citations().getFirst();
        assertThat(citation.chunkId()).isEqualTo(1L);
        assertThat(citation.quotes()).isEmpty();
        assertThat(citation.content()).isEqualTo(CONTENT);
    }

    @Test
    void 고른_청크에서도_모델의_대상이_원문에_없으면_유보한다() {
        modelReturns(answeredAbout(List.of("우산"), List.of("보관함"), "3일 전까지입니다.", evidence("S1", CONTENT)));

        assertNoEvidence(askSelected(GUEST_QUESTION, doc(1)));
    }

    @Test
    void 원문_안내도_응답_직전에_다시_확인한다() {
        modelReturns(answered("3일 전까지입니다.", evidence("S1", CONTENT)));
        when(retrievalService.isStillValid(any())).thenReturn(false);

        assertNoEvidence(askSelected(GUEST_QUESTION, doc(1)));
    }

    private static void assertOriginal(ChatAnswerResponse response) {
        assertThat(response.status()).isEqualTo(AnswerStatus.ANSWERED);
        assertThat(response.answer())
                .isEqualTo("질문에 대한 답이 아니라 문서의 '보관함' 원문입니다. 질문하신 내용에 해당하는지 확인해주세요.");
        assertThat(response.message()).isNull();
        assertThat(response.choices()).isEmpty();
        assertThat(response.citations()).extracting(ChatAnswerResponse.Citation::id).containsExactly("S1");
    }

    private static ChunkDocument patrol(long chunkId) {
        return chunk(1, chunkId).title("순찰 수당").content(PATROL).manual().build();
    }
}
