package com.easypolicy.board;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ApiTest;
import org.junit.jupiter.api.Test;

class BoardApiTest extends ApiTest {

    @Test
    void createsActiveBoardAndListsIt() throws Exception {
        long id = readNumber(postJson("{\"name\":\"  복지규정  \"}", "/api/boards")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("복지규정"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.activePostId").isEmpty()), "$.data.id");

        getJson("/api/boards").andExpect(status().isOk()).andExpect(jsonPath("$.data[*].id").value(hasItem((int) id)));
    }

    @Test
    void acceptsNameUpTo100Characters() throws Exception {
        postJson("{\"name\":\"%s\"}".formatted("가".repeat(100)), "/api/boards").andExpect(status().isCreated());
        postJson("{\"name\":\"%s\"}".formatted("가".repeat(101)), "/api/boards")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.details[0].field").value("name"))
                .andExpect(jsonPath("$.details[0].reason").value("게시판 이름은 100자까지 입력할 수 있습니다."));
    }

    @Test
    void rejectsBlankNameAndBrokenJson() throws Exception {
        postJson("{\"name\":\" \"}", "/api/boards").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("name"));
        postJson("{", "/api/boards").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }
}
