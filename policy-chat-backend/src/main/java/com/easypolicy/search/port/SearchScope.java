package com.easypolicy.search.port;

import java.time.LocalDate;
import java.util.List;

/** 검색해도 되는 범위. {@code postIds}는 발행 중인 글이고 {@code date}는 시행일을 판정하는 기준일이다. */
public record SearchScope(List<Long> postIds, LocalDate date) {
    public SearchScope {
        postIds = List.copyOf(postIds);
    }
}
