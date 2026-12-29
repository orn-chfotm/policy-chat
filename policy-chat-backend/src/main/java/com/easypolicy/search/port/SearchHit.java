package com.easypolicy.search.port;

/** 검색 결과 하나. {@code chunk}의 {@code embedding}은 null이고 {@code score}는 ES의 {@code _score} 원값이다. */
public record SearchHit(ChunkDocument chunk, double score) {
}
