package com.easypolicy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** API 테스트의 공통 설정. 같은 컨테이너와 컨텍스트를 함께 쓴다. */
@SpringBootTest(properties = {
        "easy-policy.storage.path=build/test-files",
        "easy-policy.parsing.max-pages=3",
        "easy-policy.parsing.poll-delay=100ms"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class ApiTest {

    @Autowired
    protected MockMvc mvc;

    protected ResultActions getJson(String path, Object... args) throws Exception {
        return mvc.perform(get(path, args));
    }

    protected ResultActions postJson(String body, String path, Object... args) throws Exception {
        return mvc.perform(post(path, args).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions putJson(String body, String path, Object... args) throws Exception {
        return mvc.perform(put(path, args).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions patchJson(String body, String path, Object... args) throws Exception {
        return mvc.perform(patch(path, args).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions deletePath(String path, Object... args) throws Exception {
        return mvc.perform(delete(path, args));
    }

    protected ResultActions upload(long postId, byte[]... pdfs) throws Exception {
        var request = multipart("/api/posts/{id}/files", postId);
        for (byte[] pdf : pdfs) {
            request.file(new MockMultipartFile("files", "규정.pdf", "application/pdf", pdf));
        }
        return mvc.perform(request);
    }

    protected static <T> T read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), path);
    }

    protected long createBoard() throws Exception {
        return readNumber(postJson("{\"name\":\"복지규정\"}", "/api/boards"), "$.data.id");
    }

    protected long createPost() throws Exception {
        return readNumber(postJson("{\"title\":\"2026년 복지규정\"}", "/api/boards/{id}/posts", createBoard()),
                "$.data.id");
    }

    protected static long readNumber(ResultActions result, String path) throws Exception {
        return ApiTest.<Number>read(result, path).longValue();
    }

    /** 청크 저장 요청의 청크 하나. 값이 없으면 null을 넘긴다. */
    protected static String node(String key, Long id, String parentKey, String type, String content, String sources) {
        return """
                {"key":"%s","id":%s,"parentKey":%s,"type":"%s","title":"제목 %s","content":"%s","sources":[%s]}"""
                .formatted(key, id, parentKey == null ? null : '"' + parentKey + '"', type, key, content, sources);
    }

    protected static String relation(String source, String target, String type) {
        return "{\"sourceKey\":\"%s\",\"targetKey\":\"%s\",\"relationType\":\"%s\"}".formatted(source, target, type);
    }

    protected ResultActions saveChunks(long postId, String nodes, String relations) throws Exception {
        String updatedAt = read(getJson("/api/posts/{id}/chunks", postId), "$.data.updatedAt");
        return saveChunks(postId, updatedAt, nodes, relations);
    }

    protected ResultActions saveChunks(long postId, String updatedAt, String nodes, String relations)
            throws Exception {
        return putJson("{\"updatedAt\":\"%s\",\"chunks\":[%s],\"relations\":[%s]}"
                .formatted(updatedAt, nodes, relations), "/api/posts/{id}/chunks", postId);
    }
}
