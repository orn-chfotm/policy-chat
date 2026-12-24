# Elasticsearch 인덱스와 기능 범위

> 근거: 기술서 v6.0 §04, §10, §12, §17, §18, §24

## 1. 인덱스 원칙

- 공통 인덱스 `regulations-v1` 하나에 검색 가능한 청크를 저장한다. 게시판마다 인덱스를 따로 만들지 않는다.
- 문서 `_id`는 `postId:chunkId`다. 승인 이후 내용이 불변이므로 재시도할 때 같은 ID로 upsert한다.
- BGE 모델 profile은 전체 게시판에서 고정한다. 모델을 교체하면 모든 활성 글을 별도 인덱스로 재임베딩·검증한 뒤 검색 인덱스를 전환한다.
- 색인 Worker가 Job을 시작할 때 인덱스가 없으면 만든다. 있으면 `_meta.modelProfile`을 확인하고 [모델 profile](../../ai/ollama/01-models.md)과 다르면 발행을 실패시킨다. ES가 꺼져 있어도 backend는 시작된다.

## 2. 필드

| 필드 | 타입 / 의미 |
|---|---|
| `boardId`, `postId`, `chunkId` | keyword. 전역 고유 postId/청크 ID와 게시판 소속 |
| `parentId`, `type` | keyword. 상위 청크, 공통·예외 등 유형 구분 |
| `categoryPath` | keyword. 상위 청크 제목의 배열(위에서 아래로). 필터용이며 검색은 `breadcrumbText`가 맡는다 |
| `title`, `content` | text, Nori. 절/조항명·본문 검색 |
| `breadcrumbText` | text, Nori. `게시판 > 상위 분류 > ...` 한 줄 |
| `clauseNo` | keyword. 조항 번호 |
| `fileId` | keyword. 출처 PDF의 파일 id 배열. 직접 입력만 있으면 비운다 |
| `sourceAnchor` | 출처 목록. 저장만 하고 검색하지 않는다 |
| `relations` | 연관 청크 목록. 저장만 한다. 문맥 확장을 ES와 PostgreSQL 중 어디서 조회할지는 미결이다(Q-16) |
| `effectiveFrom`, `effectiveTo` | date, 옵션. 종료일은 exclusive, 미지정 허용 |
| `embedding` | dense_vector(1024), cosine. BGE-M3 API의 실제 차원과 고정 모델 profile 검증 |

```json
{
  "sourceAnchor": [
    { "sourceKind": "PDF", "fileId": "7", "pageStart": 12, "pageEnd": 13 },
    { "sourceKind": "MANUAL" }
  ],
  "relations": [{ "targetChunkId": "31", "relationType": "EXCEPTION" }]
}
```

## 3. 인덱스 구성

```http
PUT regulations-v1
{
  "settings": { "number_of_shards": 1, "number_of_replicas": 0 },
  "mappings": {
    "dynamic": "strict",
    "_meta": { "modelProfile": "<모델 profile>" },
    "properties": {
      "boardId": { "type": "keyword" },
      "postId": { "type": "keyword" },
      "chunkId": { "type": "keyword" },
      "parentId": { "type": "keyword" },
      "type": { "type": "keyword" },
      "categoryPath": { "type": "keyword" },
      "title": { "type": "text", "analyzer": "nori" },
      "content": { "type": "text", "analyzer": "nori" },
      "breadcrumbText": { "type": "text", "analyzer": "nori" },
      "clauseNo": { "type": "keyword" },
      "fileId": { "type": "keyword" },
      "sourceAnchor": { "type": "object", "enabled": false },
      "relations": { "type": "object", "enabled": false },
      "effectiveFrom": { "type": "date", "format": "strict_date" },
      "effectiveTo": { "type": "date", "format": "strict_date" },
      "embedding": {
        "type": "dense_vector", "dims": 1024, "index": true, "similarity": "cosine",
        "index_options": { "type": "hnsw", "m": 16, "ef_construction": 100 }
      }
    }
  }
}
```

- `dynamic: strict`라 정하지 않은 필드가 들어오면 오류가 난다.
- 서버가 한 대라 복제본(replica)은 0개다.
- 벡터 인덱스는 압축하지 않는 `hnsw`로 고정한다. 적지 않으면 ES 버전과 라이선스에 따라 종류가 달라진다.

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
