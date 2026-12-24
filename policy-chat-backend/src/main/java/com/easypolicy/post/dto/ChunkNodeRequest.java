package com.easypolicy.post.dto;

import com.easypolicy.post.domain.ChunkContent;
import com.easypolicy.post.domain.ChunkType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/** 청크 저장 요청의 청크 하나. */
public record ChunkNodeRequest(
        @Schema(description = "요청 안에서 청크를 가리키는 값. 새 청크도 부모나 연관 대상이 될 수 있다", example = "new-1")
        @NotBlank(message = "청크 구분값이 필요합니다.")
        String key,

        @Schema(description = "기존 청크 id. 새 청크는 null", example = "25")
        Long id,

        @Schema(description = "부모 청크의 key. 최상위는 null", example = "24")
        String parentKey,

        @Schema(description = "청크 유형", example = "CONTENT")
        @NotNull(message = "청크 유형을 선택해주세요.")
        ChunkType type,

        @Schema(description = "제목", example = "연차휴가")
        @NotBlank(message = "청크 제목을 입력해주세요.")
        @Size(max = 200, message = "청크 제목은 {max}자까지 입력할 수 있습니다.")
        String title,

        @Schema(description = "본문. GROUP은 비워 둔다", example = "연차휴가 신청은 사용 3일 전까지 한다.")
        @NotNull(message = "청크 본문이 필요합니다.")
        String content,

        @Schema(description = "조항 번호", example = "제25조")
        @Size(max = 50, message = "조항 번호는 {max}자까지 입력할 수 있습니다.")
        String clauseNo,

        @Schema(description = "시행 시작일", example = "2026-01-01")
        LocalDate effectiveFrom,

        @Schema(description = "시행 종료일. 정해지지 않았으면 null", example = "2026-12-31")
        LocalDate effectiveTo,

        @Schema(description = "PDF 출처. 직접 입력한 청크는 빈 목록")
        @NotNull(message = "출처 목록이 필요합니다.")
        List<@Valid @NotNull(message = "비어 있는 출처가 있습니다.") ChunkSourceRequest> sources
) {
    public ChunkNodeRequest {
        title = title == null ? null : title.strip();
        sources = sources == null ? null : List.copyOf(sources);
    }

    @Schema(hidden = true)
    @AssertTrue(message = "그룹에는 본문을 넣을 수 없습니다. 유형을 바꿔주세요.")
    public boolean isGroupContentEmpty() {
        return type != ChunkType.GROUP || content == null || content.isBlank();
    }

    @Schema(hidden = true)
    @AssertTrue(message = "시행 종료일은 시작일보다 앞설 수 없습니다.")
    public boolean isEffectivePeriodValid() {
        return effectiveFrom == null || effectiveTo == null || !effectiveTo.isBefore(effectiveFrom);
    }

    public ChunkContent toUpdate() {
        return new ChunkContent(type, title, content, clauseNo, effectiveFrom, effectiveTo);
    }
}
