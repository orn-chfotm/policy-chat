package com.easypolicy.chat.controller;

import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.chat.service.ChatFileService;
import com.easypolicy.chat.service.ChatStreamService;
import com.easypolicy.global.response.FailResponse;
import com.easypolicy.post.domain.StoredFile;
import com.easypolicy.post.service.PostFileStorage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Tag(name = "채팅", description = "질문 응답과 출처 파일")
@RestController
@RequiredArgsConstructor
public class ChatController {

    private final ChatStreamService chatStreamService;
    private final ChatFileService chatFileService;
    private final PostFileStorage postFileStorage;

    @Operation(summary = "질문 응답", description = """
            발행된 규정을 근거로 답한다. 응답은 SSE다.
            - `progress`: `{"stage":"QUEUED"|"GENERATING"|"VERIFYING"}`. 단계가 바뀔 때 보낸다.
            - `result`: 답변 본문. `error`: `FailResponse`. 둘 중 하나를 한 번 보내고 연결을 닫는다.
            - 3초마다 주석 `: ping`을 보낸다. 취소하려면 연결을 끊는다.

            `error` 이벤트의 코드: `CHAT_BUSY`(대기 제한 시간 초과), `CHAT_SELECTION_EXPIRED`, `CHAT_TIMEOUT`,
            `CHAT_UNAVAILABLE`, `INTERNAL_ERROR`.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SSE 스트림",
                    content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                            schema = @Schema(type = "string"))),
            @ApiResponse(responseCode = "400", description = "`INVALID_INPUT`: 입력값이 올바르지 않다.",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CHAT_SELECTION_EXPIRED`: 고른 청크를 지금 쓸 수 없다.",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "415", description = "`UNSUPPORTED_MEDIA_TYPE`: 본문이 JSON이 아니다.",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "503", description = "`CHAT_BUSY`: 대기열이 찼다. "
                    + "`CHAT_UNAVAILABLE`: 고른 청크를 확인할 검색 서버에 연결할 수 없다.",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FailResponse.class)))
    })
    @PostMapping("/api/chat/query")
    public ResponseEntity<SseEmitter> query(@Valid @RequestBody ChatQueryRequest request) {
        SseEmitter emitter = chatStreamService.open(request);
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .cacheControl(CacheControl.noStore())
                .header("X-Accel-Buffering", "no") // nginx가 이벤트를 모아 두지 않게 한다
                .body(emitter);
    }

    @Operation(summary = "출처 파일 원본", description = "발행 중인 글의 PDF 원본을 내려준다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공",
                    content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE,
                            schema = @Schema(type = "string", format = "binary"))),
            @ApiResponse(responseCode = "404",
                    description = "`CHAT_FILE_NOT_FOUND`: 발행 중인 글의 파일이 아니다.",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FailResponse.class)))
    })
    @GetMapping("/api/chat/posts/{postId}/files/{fileId}")
    public ResponseEntity<Resource> getFile(@Parameter(description = "게시글 id") @PathVariable Long postId,
            @Parameter(description = "파일 id") @PathVariable Long fileId) {
        StoredFile file = chatFileService.getStored(postId, fileId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.mime()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(file.originalName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(new FileSystemResource(postFileStorage.resolve(file.storageKey())));
    }
}
