package com.easypolicy.parsing.chunking;

import com.easypolicy.parsing.extract.ExtractedPdf;
import com.easypolicy.post.domain.ChunkContent;
import com.easypolicy.post.domain.ChunkType;
import com.easypolicy.post.dto.DraftChunk;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 뽑은 글을 초안 청크로 나눈다. 조가 있는 문서는 조 단위, 없는 문서는 페이지 단위다.
 * 장·절·부칙은 본문이 없는 {@code GROUP}, 표는 그 조나 페이지의 자식 {@code TABLE}이 된다.
 */
public final class DraftChunker {

    private static final int MAX_TITLE_LENGTH = 200;
    /** 본문에서 다른 조를 인용한 줄과 구별하려고 "제N조(제목)"이나 "제N조"만 있는 줄을 조의 시작으로 본다. */
    private static final Pattern CLAUSE =
            Pattern.compile("^제\\s*(\\d+)\\s*조(?:\\s*의\\s*(\\d+))?\\s*(?:[(\\[【]([^)\\]】]+)[)\\]】].*)?$");
    private static final Pattern CHAPTER = Pattern.compile("^제\\s*\\d+\\s*장(?:\\s.{0,50})?$");
    private static final Pattern SECTION = Pattern.compile("^제\\s*\\d+\\s*절(?:\\s.{0,50})?$");
    private static final Pattern ADDENDUM = Pattern.compile("^부\\s*칙(?:\\s*[(\\[<].*)?$");
    private static final Pattern APPENDIX =
            Pattern.compile("^[\\[<【(]\\s*(별\\s*표\\s*\\d*)\\s*[\\]>】)].{0,100}$");

    private final List<Draft> drafts = new ArrayList<>();
    private Draft chapter;
    private Draft section;
    private Draft current;

    private DraftChunker() {
    }

    /** 빈 페이지는 건너뛴다. 글이 하나도 없으면 빈 목록이다. */
    public static List<DraftChunk> chunk(ExtractedPdf pdf) {
        DraftChunker chunker = new DraftChunker();
        boolean hasClause = pdf.pages().stream().flatMap(page -> page.blocks().stream())
                .anyMatch(block -> !block.table() && CLAUSE.matcher(block.text()).matches());
        for (ExtractedPdf.Page page : pdf.pages()) {
            if (!hasClause) {
                chunker.current = null;
            }
            for (ExtractedPdf.Block block : page.blocks()) {
                chunker.add(block, page.number(), hasClause);
            }
        }
        return chunker.toChunks();
    }

    private void add(ExtractedPdf.Block block, int page, boolean byClause) {
        if (block.table()) {
            Draft table = open(ChunkType.TABLE, current == null ? section() : current,
                    current == null ? "표" : current.title, null, page);
            table.append(block.text(), page);
            return;
        }
        if (!byClause || !startNew(block.text(), page)) {
            if (current == null) {
                current = open(ChunkType.CONTENT, section(), block.text(), null, page);
            }
            current.append(block.text(), page);
        }
    }

    /** 제목 줄이면 새 청크를 열고 true를 반환한다. */
    private boolean startNew(String line, int page) {
        Matcher clause = CLAUSE.matcher(line);
        Matcher appendix = APPENDIX.matcher(line);
        if (clause.matches()) {
            String clauseNo = "제" + clause.group(1) + "조" + (clause.group(2) == null ? "" : "의" + clause.group(2));
            String title = clause.group(3) == null ? clauseNo : clause.group(3).strip();
            current = open(ChunkType.CONTENT, section(), title, clauseNo, page);
            current.append(line, page);
        } else if (appendix.matches()) {
            chapter = null;
            section = null;
            current = open(ChunkType.CONTENT, null, line, appendix.group(1), page);
            current.append(line, page);
        } else if (CHAPTER.matcher(line).matches() || ADDENDUM.matcher(line).matches()) {
            chapter = open(ChunkType.GROUP, null, line, null, page);
            section = null;
            current = null;
        } else if (SECTION.matcher(line).matches()) {
            section = open(ChunkType.GROUP, chapter, line, null, page);
            current = null;
        } else {
            return false;
        }
        return true;
    }

    private Draft section() {
        return section == null ? chapter : section;
    }

    private Draft open(ChunkType type, Draft parent, String title, String clauseNo, int page) {
        Draft draft = new Draft(String.valueOf(drafts.size()), parent, type,
                title.length() <= MAX_TITLE_LENGTH ? title : title.substring(0, MAX_TITLE_LENGTH), clauseNo, page);
        drafts.add(draft);
        return draft;
    }

    private List<DraftChunk> toChunks() {
        return drafts.stream().map(draft -> new DraftChunk(draft.key,
                draft.parent == null ? null : draft.parent.key,
                new ChunkContent(draft.type, draft.title, draft.content.toString(), draft.clauseNo, null, null),
                draft.pageStart, draft.pageEnd)).toList();
    }

    private static final class Draft {

        private final String key;
        private final Draft parent;
        private final ChunkType type;
        private final String title;
        private final String clauseNo;
        private final int pageStart;
        private final StringBuilder content = new StringBuilder();
        private int pageEnd;

        private Draft(String key, Draft parent, ChunkType type, String title, String clauseNo, int page) {
            this.key = key;
            this.parent = parent;
            this.type = type;
            this.title = title;
            this.clauseNo = clauseNo;
            this.pageStart = page;
            this.pageEnd = page;
        }

        private void append(String text, int page) {
            if (!content.isEmpty()) {
                content.append('\n');
            }
            content.append(text);
            pageEnd = page;
        }
    }
}
