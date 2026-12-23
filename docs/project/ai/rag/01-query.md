# 질문 응답 (RAG)

> 근거: 기술서 v6.0 §16, §17, §19, §20, §21, §23 · 변경: [overview/03-decisions](../../overview/03-decisions.md) D-02, D-03, D-09

## 1. 원칙

- **답변의 근거는 발행된 회사 내부 공식 문서뿐이다.** 모델의 일반 지식으로 답하지 않는다. 근거를 확인할 수 없으면 답하지 않고 유보한다.
- 검색 순서는 AI 영역이 제어한다. 질문당 기본 호출은 **BGE-M3 1회, Qwen 1회**다. 검색 판단용 Qwen 선행 호출은 하지 않는다.
- 사용자 식별이 없는 현재는 모든 게시판이 검색 대상이다. 권한을 도입하면 허용된 게시판으로 제한한다.
- 사용자에게 허용된 게시판의 현재 `active_post_id`만, 허용된 활성 글 전체를 대상으로 한 번에 검색한다. 모델로 게시판을 먼저 분류하지 않는다.
- 근거가 부족하면 Qwen을 호출하지 않고 `NO_EVIDENCE`를 반환할 수 있다.

## 2. 처리 순서

| # | 주체 | 동작 |
|---|---|---|
| 1 | 사용자 → 업무 영역 | 질문 |
| 2 | 업무 영역 → AI 영역 | 질문 전달 |
| 3~4 | AI 영역 ↔ 업무 영역 | 검색 scope 요청, 활성 postId/ACL 수신 |
| 5~6 | AI 영역 ↔ BGE-M3 | 질문 임베딩(1024차원) |
| 7~8 | AI 영역 ↔ ES | BM25 + kNN/filter, 관련 원문/출처 |
| 9 | AI 영역 | RRF, 문맥 조합 |
| 10~11 | AI 영역 ↔ Qwen | 질문 + 규정 원문, 최종 답변 |
| 12 | AI 영역 → 업무 영역 | 검증된 답변/근거 |
| 13 | 업무 영역 → 사용자 | 응답/출처 |

개념 코드(기술서의 구조 설명용. `managementClient`는 업무 영역 호출로, `AuthContext`는 사용자 식별을 도입할 때 쓴다):

```java
Answer answer(Question q, AuthContext auth) {
  Scope scope = managementClient.currentScope(auth);
  float[] vector = embeddingPort.embed(q.text());
  var hits = retrieval.hybridSearch(q.text(), vector, scope);
  var context = contextBuilder.expandAndLimit(hits, scope);
  if (context.isInsufficient()) return Answer.noEvidence();
  var result = chatPort.generate(q, context); // Qwen 1회
  return citationValidator.verifyAndReauthorize(result, context, auth);
}
```

## 3. 검색 규칙 (초기 구현)

| 단계 | 규칙 |
|---|---|
| 검색 범위 | 업무 영역이 요청 주체의 board 권한과 활성 postId 목록을 계산. 빈 범위면 검색하지 않고 유보 |
| Dense | 질문 embedding 1회, top k 20, num_candidates 100(가정). `knn.filter`에 활성 postId와 시행일 조건 |
| Lexical | Nori multi_match(`title^2`, `content`, `breadcrumbText`), 정확한 `clauseNo` 가중치. 같은 scope를 `bool.filter`로 적용 |
| 호출 | 두 검색은 병렬 또는 `_msearch` |
| 결합 | Java RRF. 상위 3~5개 후보 선택 |

kNN 요청 예시(`<...>`는 자리표시, P003·P008은 가상의 활성 글):

```http
POST regulations-v1/_search
{"size":20, "_source":["postId","chunkId","title","content","sourceAnchor"],
  "knn":{"field":"embedding","query_vector":<q>,"k":20,
    "num_candidates":100,"filter":{"bool":{"filter":[
      {"terms":{"postId":["P003","P008"]}},
      <effective-date-filter>
    ]}}}}
```

**시행일 조건 (Asia/Seoul 기준):** (시작일 ≤ 현재 또는 미지정) AND (종료일 > 현재 또는 미지정)

## 4. RRF

`rank score = sum(1 / (60 + rank))`, rank는 1부터 시작한다.

```java
for (List<Hit> hits : List.of(lexicalHits, denseHits)) {
  for (int i = 0; i < hits.size(); i++) {
    Hit hit = hits.get(i);
    String key = hit.postId() + ":" + hit.chunkId();
    scores.merge(key, 1.0 / (60 + i + 1), Double::sum);
  }
}
// score 내림차순 + 동일 점수 안정적인 tie-break; top 3~5 선별
```

- BM25와 벡터의 원점수는 쓰지 않고 순위로만 결합한다.
- 한쪽 검색 결과에 없는 항목은 그 검색의 점수를 0으로 본다.

## 5. 문맥 구성

```text
핵심 청크 top 3~5 → 관계 확장(parent/common) → 중복 제거(권한·시행일) → 프롬프트(토큰 예산)
```

- 관계 확장은 관리자가 연결한 `chunk_relations`와 부모-자식 구조를 쓴다. 모델이 관계를 추측하지 않는다.
- 같은 활성 글의 부모/공통/예외/참조 청크만 제한적으로 조회한다. **부모 전체를 전달하지 않는다.**
- 표·예외는 의미 단위로 함께 전달하고, 관련 없는 규정은 제외한다.

| 질문 유형 | 전략 |
|---|---|
| 연차휴가 일수 | 연차휴가 핵심 조항 + 일수 계산 예외 |
| 경조사휴가 신청 | 경조사휴가 + 공통 신청 절차 + 해당 예외 |
| 연차와 병가의 차이 | 두 종류의 핵심 청크 + 공통 규정 |
| 어떤 휴가가 있나 | 허용된 부모 그룹의 하위 제목/승인 요약 + 필요한 근거 |
| 휴가 신청 문의 | 공통 절차가 있으면 답변. 종류에 따라 다르면 사용자에게 확인 요청 |
| 근거 부족/상충 | `NO_EVIDENCE`/`CONFLICT`. 추측 금지, 담당 부서 문의 |

**토큰 예산 (운영 초기값):** 모델 context 4K~8K, 검색 원문 2K~4K, 출력 300~500 토큰. 나머지는 질문·지침·최근 대화에 배정한다. 모델 tokenizer로 실측하고 입력 길이를 제한한다. 필수 근거가 잘리면 답변을 유보한다.

## 6. 권한 재검증 지점

사용자 식별이 없으므로 권한 항목은 도입할 때 적용한다([overview/03-decisions](../../overview/03-decisions.md) D-03). 활성 글·시행일·출처 검증은 지금 적용한다.

| 단계 | 검증 |
|---|---|
| 업무 영역 | 인증 주체로 게시판 권한과 `active_post_id` 계산. 클라이언트가 보낸 권한 목록은 신뢰하지 않음 |
| BM25 | `bool.filter`에 허용된 활성 postId와 시행일. 게시판 소속 확인 |
| kNN | 같은 postId 범위를 `knn.filter`에 넣어 pre-filter. 문서 ACL이 있으면 같은 조건 추가 |
| 문맥 확장 | 관련 청크도 같은 활성 글·scope인지 재검증. ID 직접 get으로 우회 금지 |
| 응답 직전 | 출처 존재, 권한, 시행일, `active_post_id` 재검증. 바뀌었으면 재조회 또는 유보 |

## 7. 답변 검증

- 모델 출력에서 출처 ID를 추출해 존재·권한·지원 근거를 검증한다.
- 수치·예외·날짜를 실제 원문이 지지하는지 평가한다.
- 모델의 생각 출력은 전달하지 않는다.
- 응답 형식은 [backend/01-api-contract](../../backend/01-api-contract.md) 4절, 프롬프트 규칙은 [ai/ollama/01-models](../ollama/01-models.md)를 따른다.
