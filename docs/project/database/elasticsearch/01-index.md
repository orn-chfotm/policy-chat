# Elasticsearch 인덱스와 기능 범위

> 근거: 기술서 v6.0 §04, §10, §12, §17, §18, §24

## 1. 인덱스 원칙

- 공통 인덱스 `regulations-v1` 하나에 검색 가능한 청크를 저장한다. 게시판마다 인덱스를 따로 만들지 않는다.
- 문서 `_id`는 `postId:chunkId`다. 승인 이후 내용이 불변이므로 재시도할 때 같은 ID로 upsert한다.
- BGE 모델 profile은 전체 게시판에서 고정한다. 모델을 교체하면 모든 활성 글을 별도 인덱스로 재임베딩·검증한 뒤 검색 인덱스를 전환한다.

## 2. 필드

| 필드 | 타입 / 의미 |
|---|---|
| `boardId`, `postId`, `chunkId` | keyword. 전역 고유 postId/청크 ID와 게시판 소속 |
| `parentId`, `categoryPath`, `type` | keyword / text multi-field. 상위 경로·그룹·공통·예외 구분 |
| `title`, `content`, `breadcrumbText` | text, Nori. 절/조항명·본문·상위 분류 검색 |
| `clauseNo`, `fileId`, `sourceAnchor` | keyword / 출처 metadata. 직접 입력은 원본 페이지 대신 직접 입력으로 표시 |
| `effectiveFrom`, `effectiveTo` | date, 옵션. 종료일은 exclusive, 미지정 허용 |
| `embedding` | dense_vector(1024), cosine. BGE-M3 API의 실제 차원과 고정 모델 profile 검증 |

## 3. Mapping 발췌

기술서의 필수 필드 발췌이며 완성본이 아니다. 실제 migration에는 `categoryPath`, `sourceAnchor`, 관계 metadata, indexing 설정을 추가한다. 2절의 `type`, `fileId`도 이 발췌에 없다.

```http
PUT regulations-v1
{ "mappings": { "properties": {
    "boardId":{"type":"keyword"}, "postId":{"type":"keyword"},
    "chunkId":{"type":"keyword"}, "parentId":{"type":"keyword"},
    "clauseNo":{"type":"keyword"}, "title":{"type":"text","analyzer":"nori"},
    "content":{"type":"text","analyzer":"nori"},
    "breadcrumbText":{"type":"text","analyzer":"nori"},
    "effectiveFrom":{"type":"date"}, "effectiveTo":{"type":"date"},
    "embedding":{"type":"dense_vector","dims":1024,
      "index":true,"similarity":"cosine"}
} } }
```

## 4. 사용할 기능 (Basic)

| 기능 | 활용 |
|---|---|
| dense_vector / HNSW kNN / cosine | BGE-M3 벡터 저장·의미 유사도 검색 |
| kNN filter (pre-filter) | 허용된 최신본 범위에서 top k 탐색 |
| script_score / exact cosine | 소규모 후보 정밀 비교, ANN 기준 평가. 전체 대규모 스캔 주의 |
| Nori / BM25 / multi_match | 한국어 형태소, 제목·본문·breadcrumb 검색 |
| match / match_phrase / fuzzy | 일반 문장, 정확 표현, 오타 대응. 정확 번호에는 fuzzy 금지 |
| term / terms / range / bool.filter | 조항 번호, 문서/게시글 ID, 시행일, ACL 범위 필터 |
| 필드 boost / highlighting | 규정명·조항 번호 우대, 검색 근거 UI 강조 |
| 사용자 사전 / 동의어 분석 | 사내 약어·규정명. 고정 분석기 설정, 변경 시 버전 정책 |
| _msearch / _bulk / refresh | BM25+kNN 일괄 호출, 대량 색인·검증 |
| Snapshot / 기본 TLS·RBAC | 기본 백업, 서비스 계정, 인덱스 단위 권한 |

## 5. 사용하지 않는 기능

| 기능 | 사유 | 대체 |
|---|---|---|
| 내장 RRF·Linear retriever | 유료 | Java RRF |
| DLS/FLS, ES 내장 SSO | 유료 | Spring Security + RDB ACL + ES query filter |
| ELSER / Elastic ML·Rerank | 사용 제외 | Ollama BGE-M3 및 Qwen. 필요 시 별도 무료 로컬 reranker 검토 |
| semantic_text / Inference API / ML 모델 관리 | 버전·기능별 조건이 다름 | 필수 경로에서 제외 |

## 6. 라이선스 상태

- 시작 설정에 `xpack.license.self_generated.type=basic`을 둔다.
- `GET /_license` 결과가 `type=basic`, `status=active`인지 확인한다.
- Trial 활성화와 Trial 상태의 테스트를 금지한다. 수용 테스트는 Basic 상태에서 통과해야 한다.

검색 질의는 [ai/rag/01-query](../../ai/rag/01-query.md), 색인 절차는 [backend/03-indexing-and-publication](../../backend/03-indexing-and-publication.md)를 따른다.
