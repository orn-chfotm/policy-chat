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
    void wrapsUnknownPathAndMethod() throws Exception {
        getJson("/api/none").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        putJson("{}", "/api/boards").andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }
}
