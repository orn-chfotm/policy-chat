package com.easypolicy.chat.code;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 기대값은 API 계약의 오류 표다. */
class ChatExceptionCodeTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CHAT_SELECTION_EXPIRED | 409 | 그 사이 규정이 바뀌었습니다. 다시 질문해주세요.",
            "CHAT_BUSY | 503 | 질문이 많아 지금은 답할 수 없습니다. 잠시 후 다시 시도해주세요.",
            "CHAT_TIMEOUT | 504 | 답변을 만드는 데 시간이 너무 오래 걸립니다. 잠시 후 다시 시도해주세요.",
            "CHAT_UNAVAILABLE | 503 | 지금은 답변할 수 없습니다. 잠시 후 다시 시도해주세요.",
            "CHAT_FILE_NOT_FOUND | 404 | 파일을 찾을 수 없습니다. 규정이 바뀌었을 수 있습니다."
    })
    void 계약의_상태와_문구다(ChatExceptionCode code, int status, String message) {
        assertThat(code.getStatus().value()).isEqualTo(status);
        assertThat(code.getCode()).isEqualTo(code.name());
        assertThat(code.getMessage()).isEqualTo(message);
    }
}
