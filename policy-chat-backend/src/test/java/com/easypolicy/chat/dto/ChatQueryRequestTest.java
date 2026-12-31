package com.easypolicy.chat.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** 질문 요청의 경계값. */
class ChatQueryRequestTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\n\t ", "　"})
    void 비었거나_공백뿐이면_거부한다(String question) {
        assertThat(invalidFields(new ChatQueryRequest(question, null))).containsExactly("question");
    }

    @Test
    void 앞뒤_공백을_뺀_1자와_500자는_통과한다() {
        assertThat(invalidFields(new ChatQueryRequest(" 가 ", null))).isEmpty();
        var longest = new ChatQueryRequest("  " + "가".repeat(500) + " \n", null);

        assertThat(invalidFields(longest)).isEmpty();
        assertThat(longest.question()).isEqualTo("가".repeat(500));
    }

    @Test
    void 앞뒤_공백을_빼고_501자면_거부한다() {
        assertThat(invalidFields(new ChatQueryRequest("가".repeat(501), null))).containsExactly("question");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "null | 25 | selected.postId",
            "3 | null | selected.chunkId",
            "0 | 25 | selected.postId",
            "3 | -1 | selected.chunkId"
    })
    void 고른_청크의_값은_모두_필수이고_양수다(Long postId, Long chunkId, String field) {
        var request = new ChatQueryRequest("질문", new ChatQueryRequest.Selected(postId, chunkId, false));

        assertThat(invalidFields(request)).containsExactly(field);
    }

    @Test
    void 계약의_요청_JSON을_읽는다() {
        var request = JsonMapper.builder().build().readValue(
                "{\"question\":\"휴가는 며칠 전에 신청하나요?\",\"selected\":{\"postId\":3,\"chunkId\":25}}",
                ChatQueryRequest.class);

        assertThat(request).isEqualTo(new ChatQueryRequest("휴가는 며칠 전에 신청하나요?",
                new ChatQueryRequest.Selected(3L, 25L, false)));
        assertThat(invalidFields(request)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "                     | false",
            ",\"sourceOnly\":null  | false",
            ",\"sourceOnly\":false | false",
            ",\"sourceOnly\":true  | true"
    })
    void sourceOnly는_없으면_false다(String field, boolean expected) {
        String json = "{\"question\":\"질문\",\"selected\":{\"postId\":3,\"chunkId\":25" + (field == null ? "" : field)
                + "}}";

        var request = JsonMapper.builder().build().readValue(json, ChatQueryRequest.class);

        assertThat(request.selected().sourceOnly()).isEqualTo(expected);
        assertThat(invalidFields(request)).isEmpty();
    }

    private static Set<String> invalidFields(ChatQueryRequest request) {
        return VALIDATOR.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .collect(java.util.stream.Collectors.toSet());
    }
}
