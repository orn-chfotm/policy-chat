package com.easypolicy.global;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ApiTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OpenApiTest extends ApiTest {

    @Test
    void documentsFailuresAndHidesValidationMethods() throws Exception {
        var docs = getJson("/v3/api-docs").andExpect(status().isOk());
        String fail = "#/components/schemas/FailResponse";
        docs.andExpect(jsonPath("$.paths['/api/posts/{id}/approve'].post.responses['409'].content['*/*'].schema.$ref")
                        .value(fail))
                .andExpect(jsonPath("$.paths['/api/posts/{id}/approve'].post.responses['400'].content['*/*'].schema.$ref")
                        .value(fail))
                .andExpect(jsonPath("$.paths['/api/posts/{id}/approve'].post.requestBody.required").value(true))
                .andExpect(jsonPath("$.paths['/api/boards'].get.responses['500'].content['application/json'].schema.$ref")
                        .value(fail))
                .andExpect(jsonPath("$.components.schemas.FailResponse.properties.code").exists())
                .andExpect(jsonPath("$.components.schemas.ChunkNodeRequest.properties.groupContentEmpty")
                        .doesNotExist());
        Map<String, Map<String, Object>> paths = read(docs, "$.paths");
        List<Object> withoutError = paths.values().stream().flatMap(path -> path.values().stream())
                .filter(operation -> !operation.toString().contains("INTERNAL_ERROR")).toList();
        assertThat(withoutError).isEmpty();
    }

    @Test
    void documentsPostDeleteResponses() throws Exception {
        String fail = "#/components/schemas/FailResponse";
        String delete = "$.paths['/api/posts/{id}'].delete";
        getJson("/v3/api-docs").andExpect(status().isOk())
                .andExpect(jsonPath(delete + ".responses['204']").exists())
                .andExpect(jsonPath(delete + ".responses['404'].content['*/*'].schema.$ref").value(fail))
                .andExpect(jsonPath(delete + ".responses['404'].description")
                        .value(org.hamcrest.Matchers.containsString("POST_DELETE_FAILED")))
                .andExpect(jsonPath(delete + ".responses['409'].content['*/*'].schema.$ref").value(fail))
                .andExpect(jsonPath(delete + ".responses['409'].description").value(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("POST_PUBLISHED_NOT_DELETABLE"),
                        org.hamcrest.Matchers.containsString("POST_INDEXING_IN_PROGRESS"),
                        org.hamcrest.Matchers.containsString("POST_PARSING_IN_PROGRESS"))));
    }

    @Test
    void documentsChatApis() throws Exception {
        String fail = "#/components/schemas/FailResponse";
        String query = "$.paths['/api/chat/query'].post";
        String file = "$.paths['/api/chat/posts/{postId}/files/{fileId}'].get";
        var docs = getJson("/v3/api-docs").andExpect(status().isOk())
                .andExpect(jsonPath(query + ".summary").isNotEmpty())
                .andExpect(jsonPath(query + ".requestBody.required").value(true))
                .andExpect(jsonPath(query + ".responses['200'].content['text/event-stream']").exists())
                .andExpect(jsonPath(file + ".summary").isNotEmpty())
                .andExpect(jsonPath(file + ".responses['200'].content['application/pdf']").exists())
                .andExpect(jsonPath(file + ".responses['404'].description")
                        .value(org.hamcrest.Matchers.containsString("CHAT_FILE_NOT_FOUND")));
        // SSE의 이벤트 형식은 설명으로 적는다
        assertThat(ApiTest.<String>read(docs, query + ".description"))
                .contains("progress", "result", "error", "QUEUED", "GENERATING", "VERIFYING", ": ping",
                        "CHAT_BUSY", "CHAT_TIMEOUT", "CHAT_UNAVAILABLE");
        Map<String, Object> responses = read(docs, query + ".responses");
        assertThat(responses).containsKeys("400", "409", "415", "503", "500");
        for (String code : List.of("400", "409", "415", "503")) {
            docs.andExpect(jsonPath(query + ".responses['" + code + "'].content['application/json'].schema.$ref")
                    .value(fail));
        }
        assertThat(responses.get("400").toString()).contains("INVALID_INPUT");
        assertThat(responses.get("409").toString()).contains("CHAT_SELECTION_EXPIRED");
        assertThat(responses.get("503").toString()).contains("CHAT_BUSY", "CHAT_UNAVAILABLE");
        assertThat(ApiTest.<Object>read(docs, file + ".responses['404'].content").toString()).contains(fail);
    }

    @Test
    void documentsOptionalSourceOnly() throws Exception {
        var docs = getJson("/v3/api-docs").andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.Selected.properties.sourceOnly.type").value("boolean"));
        assertThat(ApiTest.<Object>read(docs, "$.components.schemas.Selected").toString())
                .doesNotContain("required=[postId, chunkId, sourceOnly]");
    }

    @Test
    void wrapsUnknownPathAndMethod() throws Exception {
        getJson("/api/none").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        putJson("{}", "/api/boards").andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }
}
