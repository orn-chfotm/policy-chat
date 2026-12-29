package com.easypolicy.chat.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ApiTest;
import com.easypolicy.chat.service.AnswerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

class ChatCorsApiTest extends ApiTest {

    private static final String ALLOWED = "http://localhost:5173";
    private static final String OTHER = "http://evil.example";

    @MockitoBean
    private AnswerService answerService;

    private final FakeAnswers answers = new FakeAnswers();

    @BeforeEach
    void setUp() {
        answers.install(answerService);
        answers.call("질문").release.countDown();
    }

    @AfterEach
    void tearDown() {
        answers.releaseAll();
    }

    @Test
    void allowsPreflightFromConfiguredOrigin() throws Exception {
        preflight("/api/chat/query", ALLOWED, "POST", "content-type")
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, "POST"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, "content-type"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void allowsRequestFromConfiguredOrigin() throws Exception {
        query(ALLOWED, "{\"question\":\"질문\"}")
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void addsAllowOriginToPreStreamFailure() throws Exception {
        query(ALLOWED, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED));
    }

    @ParameterizedTest
    @CsvSource({"PUT, content-type", "DELETE, content-type", "POST, authorization"})
    void rejectsOtherMethodsAndHeaders(String method, String requestHeader) throws Exception {
        preflight("/api/chat/query", ALLOWED, method, requestHeader)
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void rejectsOtherOriginWithoutCallingAnswerService() throws Exception {
        preflight("/api/chat/query", OTHER, "POST", "content-type")
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        query(OTHER, "{\"question\":\"질문\"}")
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        verifyNoInteractions(answerService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/boards", "/api/posts/1", "/api/posts/1/publish", "/api/posts/1/files/1",
            "/api/chat/posts/1/files/1"})
    void doesNotOpenCorsForOtherApis(String path) throws Exception {
        for (String method : new String[] {"GET", "POST", "DELETE"}) {
            preflight(path, ALLOWED, method, "content-type")
                    .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        }
    }

    private ResultActions preflight(String path, String origin, String method, String requestHeader)
            throws Exception {
        return mvc.perform(options(path)
                .header(HttpHeaders.ORIGIN, origin)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, requestHeader));
    }

    private ResultActions query(String origin, String body) throws Exception {
        return mvc.perform(post("/api/chat/query").header(HttpHeaders.ORIGIN, origin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
