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
    void changesStatusOnly() throws Exception {
        long id = createBoard();
        for (String status : new String[] {"INACTIVE", "ACTIVE"}) {
            patchJson("{\"status\":\"%s\"}".formatted(status), "/api/boards/{id}", id).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value(status))
                    .andExpect(jsonPath("$.data.name").value("복지규정"));
            getJson("/api/boards").andExpect(jsonPath("$.data[?(@.id == %d)].status".formatted(id)).value(status));
        }
        patchJson("{}", "/api/boards/{id}", id).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("status"));
        patchJson("{\"status\":\"CLOSED\"}", "/api/boards/{id}", id).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        patchJson("{\"status\":\"ACTIVE\"}", "/api/boards/0").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BOARD_UPDATE_FAILED"))
                .andExpect(jsonPath("$.message").value("수정할 게시판이 없습니다. 이미 삭제되었을 수 있습니다."));
    }

    @Test
    void rejectsBlankNameAndBrokenJson() throws Exception {
        postJson("{\"name\":\" \"}", "/api/boards").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("name"));
        postJson("{", "/api/boards").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }
}
