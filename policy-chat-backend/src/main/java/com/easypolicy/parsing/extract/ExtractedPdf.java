package com.easypolicy.parsing.extract;

import java.util.List;

/** PDF에서 뽑은 글. 페이지는 순서대로이고, 페이지 안의 블록은 위에서 아래 순서다. */
public record ExtractedPdf(List<Page> pages) {

    /** @param number 1부터 센 페이지 번호 */
    public record Page(int number, List<Block> blocks) {
    }

    /** 글 한 줄 또는 표 하나. 표는 행을 줄바꿈으로, 칸을 {@code |}로 나눈 글이다. */
    public record Block(boolean table, String text) {
    }
}
