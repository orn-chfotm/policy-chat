package com.easypolicy.chat.service;

import static com.easypolicy.search.SearchFixtures.chunk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.easypolicy.chat.code.ChatExceptionCode;
import com.easypolicy.chat.dto.AnswerStatus;
import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.SearchException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 확인에서 고른 청크({@code sourceOnly})는 모델 없이 원문을 보인다. */
class AnswerSourceOnlyTest extends AnswerTestSupport {

    private static final ChatQueryRequest REQUEST =
            new ChatQueryRequest("게스트 사물함은 언제까지 신청하나요?", new ChatQueryRequest.Selected(1L, 1L, true));

    @Test
    void 검색과_모델_없이_직접_작성한_청크의_원문을_보인다() {
        ChunkDocument manual = detailed(doc(1), List.of("생활관"), "제4조", LocalDate.of(2026, 1, 1));
        found(manual);

        ChatAnswerResponse response = askOriginal();

        assertThat(response.status()).isEqualTo(AnswerStatus.ANSWERED);
        assertThat(response.requestId()).isEqualTo(REQUEST_ID);
        assertThat(response.answer())
                .isEqualTo("질문에 대한 답이 아니라 문서의 '보관함' 원문입니다. 질문하신 내용에 해당하는지 확인해주세요.");
        assertThat(response.citations()).containsExactly(new ChatAnswerResponse.Citation("S1", 1L, 1L, "보관함",
                List.of("생활관"), "제4조", LocalDate.of(2026, 1, 1), List.of(), List.of(), CONTENT));
        assertThat(response.choices()).isEmpty();
        verifyNoInteractions(chatPort);
        verify(retrievalService, never()).retrieve(any());
        verify(retrievalService, never()).retrieveSelected(any(), any());
        verify(retrievalService).isStillValid(List.of(manual));
    }

    @Test
    void PDF_청크는_본문_전체를_근거_하나로_담는다() {
        found(chunk(1, 1).title("보관함").content(CONTENT).pdf(8, 2, 3).build());

        ChatAnswerResponse.Citation citation = askOriginal().citations().getFirst();

        assertThat(citation.quotes()).containsExactly(CONTENT);
        assertThat(citation.content()).isNull();
        assertThat(citation.files()).containsExactly(new ChatAnswerResponse.SourceFile(8L, "부록.pdf", 2, 3));
        verifyNoInteractions(chatPort);
    }

    // 활성 글이 아님, 청크 없음, 시행일 조건은 findSelectedChunk가 빈 값으로 알린다
    @Test
    void 고른_청크를_쓸_수_없으면_만료_오류다() {
        when(retrievalService.findSelectedChunk(1L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(this::askOriginal).isInstanceOfSatisfying(ApplicationException.class,
                e -> assertThat(e.getExceptionCode()).isEqualTo(ChatExceptionCode.CHAT_SELECTION_EXPIRED));

        verifyNoInteractions(chatPort);
    }

    @Test
    void 응답_직전에_유효하지_않게_되면_유보한다() {
        found(doc(1));
        when(retrievalService.isStillValid(any())).thenReturn(false);

        assertNoEvidence(askOriginal());
    }

    @Test
    void PDF_파일_이름을_찾지_못하면_유보한다() {
        found(chunk(1, 1).title("보관함").content(CONTENT).pdf(99, 1, 1).build());

        assertNoEvidence(askOriginal());
    }

    @Test
    void ES에_연결할_수_없으면_이용_불가다() {
        when(retrievalService.findSelectedChunk(1L, 1L))
                .thenThrow(new SearchException(SearchException.Reason.UNAVAILABLE, "x"));

        assertThatThrownBy(this::askOriginal).isInstanceOfSatisfying(ApplicationException.class,
                e -> assertThat(e.getExceptionCode()).isEqualTo(ChatExceptionCode.CHAT_UNAVAILABLE));
    }

    private void found(ChunkDocument chunk) {
        when(retrievalService.findSelectedChunk(1L, 1L)).thenReturn(Optional.of(chunk));
    }

    private ChatAnswerResponse askOriginal() {
        return service().answer(REQUEST_ID, REQUEST, stages::add);
    }
}
