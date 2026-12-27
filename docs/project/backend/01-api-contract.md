# API 계약

> 근거: 기술서 v6.0 §15, §16, §21, §22, §23 · 변경: [overview/03-decisions](../overview/03-decisions.md) D-02, D-04, D-08, D-10, D-32

기술서가 정한 것은 경로·용도·주요 계약까지다. 요청·응답 필드 전체, OpenAPI, 오류 계약은 **구현 단계에서 확정**한다. 이 문서에 없는 필드나 오류 코드를 정해진 것으로 간주하지 않는다.

## 1. 공통

- 관리·사용자 API는 `/api/**`로 제공한다.
- 기술서의 `/internal/**` API는 만들지 않는다(3절).
- 응답은 [공통 형식](../../../policy-chat-backend/.claude/rules/api/01-response.md)(`{ "data": ... }` / `FailResponse`)으로 감싼다. SSE와 파일은 감싸지 않는다.
- 사용자 식별과 권한 검사는 현재 없다(D-03). 도입하면 권한은 서버가 계산한다. 클라이언트가 전달한 권한 목록은 신뢰하지 않는다.

## 2. 관리·사용자 API

| API | 용도 / 주요 계약 |
|---|---|
| `POST /api/boards` | 게시판 생성 **(추가)** |
| `GET /api/boards` | 게시판 목록 + `activePostId` **(추가)** |
| `PATCH /api/boards/{id}` | 게시판 상태 변경. 게시글과 검색에는 영향 없음 **(추가)** |
| `POST /api/boards/{id}/posts` | 빈 DRAFT 게시글 등록 |
| `GET /api/boards/{id}/posts` | 과거 글 목록 + `activePostId`, 작성/승인/발행자·상태 |
| `GET /api/posts/{id}` | 게시글 단건과 파일 목록 **(추가)** |
| `PATCH /api/posts/{id}` | DRAFT 제목 수정. 동시편집 검사 **(추가)** |
| `GET /api/posts/{id}/chunks` | 관리자용 청크 트리, 출처, 관계 **(추가)** |
| `POST /api/posts/{id}/copy` | 같은 게시판의 원본 글 전체 복제. 새 postId와 청크 ID 반환 |
| `DELETE /api/posts/{id}` | 게시글 완전 삭제. 발행 중·색인 진행 중·추출 진행 중이면 409. `204` **(추가)** |
| `POST /api/posts/{id}/files` | PDF 업로드(multipart `files`, 여러 개) 및 파싱 job. `202`. 파일당 20MB·300페이지, 게시글당 10개 |
| `GET /api/posts/{id}/parse-jobs` | 파일별 파싱 상태와 오류 **(추가)** |
| `POST /api/posts/{postId}/parse-jobs/{jobId}/retry` | `FAILED` 파싱 Job 재시도. `202` **(추가)** |
| `DELETE /api/posts/{postId}/files/{fileId}` | DRAFT의 파일과 파싱 Job 삭제. `204` **(추가)** |
| `GET /api/posts/{postId}/files/{fileId}` | 파일 원본. 게시글 소속·권한 재검증 |
| `PUT /api/posts/{id}/chunks` | DRAFT 계층 편집·직접 입력·청크 관계. 순환·소속·동시편집 검사 |
| `POST /api/posts/{id}/approve` | 검수 완료 및 내용 동결. 파싱 작업 완료, 유효성 검사, 동시편집 검사 필수 |
| `POST /api/posts/{id}/publish` | 승인된 글(`APPROVED`) 또는 과거 글(`ARCHIVED`)의 전체 색인 요청. `Idempotency-Key`, `202` + Job |
| `GET /api/jobs/{id}` | `QUEUED`/`RUNNING`/`VERIFYING`/`SUCCESS`/`FAILED`, 진행률 |
| `GET /api/posts/{id}/indexing-jobs` | 글의 색인 Job 목록. 최근 것이 먼저 **(추가)** |
| `POST /api/jobs/{id}/retry` | `FAILED` 색인 Job을 다시 `QUEUED`로. `202` **(추가)** |
| `POST /api/chat/query` | 질문, 제한 history. 출처 포함 응답 또는 SSE |

**(추가)**는 기술서 API 표에 없어 사용자 결정으로 더한 것이다. 경로는 초안이며 구현 전에 확정한다. 권한 관리 API는 대상 사용자가 없으므로 사용자 식별을 도입할 때 만든다.

### 구현한 API의 계약

발행·Job·채팅을 뺀 위 API를 구현했다. 필드와 상태별 오류 코드는 로컬의 `/swagger-ui.html`에서 확인한다. 필드만으로 알 수 없는 규칙은 다음과 같다.

- 청크 저장은 트리 전체를 보낸다. 요청에 없는 청크와 연결은 삭제한다. 순서는 목록 순서를 따른다.
- 청크는 `key`로 가리킨다(`parentKey`, `sourceKey`, `targetKey`). 새 청크는 `id`가 없어도 부모나 연관 대상이 될 수 있다.
- 조회에서 받은 `updatedAt`을 그대로 보낸다. 그 사이 다른 저장이나 텍스트 추출로 글이 바뀌었으면 409 `POST_EDIT_CONFLICT`다.
- 승인도 본문 `{ "updatedAt": ... }`을 받아 같은 검사를 한다(D-25). `updatedAt`이 없으면 400이다. 관리자가 보지 못한 내용이 동결되지 않게 한다.
- 제목 수정도 `updatedAt`을 검사한다. 열어 둔 편집기는 응답의 새 `updatedAt`으로 이어서 저장한다.
- 파일은 그 파일을 출처로 쓰는 청크가 있거나 추출이 끝나지 않았으면 지울 수 없다. 복제한 글이 같은 원본을 쓰면 저장된 원본은 남긴다. 기록을 지운 뒤 원본 파일을 지우지 못해도 `204`이며 서버에 WARN 로그(`storage_key`만)를 남긴다(게시글 삭제와 같다).
- 승인과 복제는 대기·진행 중인 추출 작업이 있으면 409다. 실패한 작업은 막지 않는다. 관리자가 직접 입력해 채울 수 있다.
- 승인하려면 본문이 있는 청크가 하나 이상 있어야 하고, `GROUP`이 아닌 청크의 본문이 비어 있으면 안 된다.

#### 수정·삭제 대상이 없을 때 (D-31)

수정·삭제할 대상이 없으면 `FailResponse`로 수정 실패·삭제 실패를 돌려준다. 화면은 `message`를 오류 알림으로 보여준다. 하드 삭제라 원래 없던 id와 이미 삭제된 id는 구별하지 않는다. 409·400 코드는 바뀌지 않았다.

| 엔드포인트 | 상태 | 코드 | message |
|---|---|---|---|
| `PATCH /api/boards/{id}` | 404 | `BOARD_UPDATE_FAILED` | 수정할 게시판이 없습니다. 이미 삭제되었을 수 있습니다. |
| `PATCH /api/posts/{id}` | 404 | `POST_UPDATE_FAILED` | 수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다. |
| `PUT /api/posts/{id}/chunks` | 404 | `POST_UPDATE_FAILED` | 수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다. |
| `DELETE /api/posts/{postId}/files/{fileId}` (글 또는 파일 없음) | 404 | `POST_FILE_DELETE_FAILED` | 이미 삭제된 파일입니다. |
| `DELETE /api/posts/{id}` | 404 | `POST_DELETE_FAILED` | 이미 삭제된 게시글입니다. |

- 조회, 생성, 승인, 복제, 발행, 재시도 API의 대상 없음은 기존 `<DOMAIN>_NOT_FOUND`(404) 그대로다.

#### 게시글 삭제 (D-32)

| 상태 | 코드 | message | 조건 |
|---|---|---|---|
| 204 | - | - | 삭제 성공. 본문 없음 |
| 404 | `POST_DELETE_FAILED` | 이미 삭제된 게시글입니다. | 원래 없던 id, 이미 지운 id |
| 409 | `POST_PUBLISHED_NOT_DELETABLE` | 발행 중인 글은 삭제할 수 없습니다. | 게시판의 `activePostId`가 이 글 |
| 409 | `POST_INDEXING_IN_PROGRESS` | 이 글을 발행하는 중입니다. 발행이 끝난 뒤 다시 시도해주세요. | 이 글의 색인 Job이 `QUEUED`·`RUNNING`·`VERIFYING` |
| 409 | `POST_PARSING_IN_PROGRESS` | 파일에서 텍스트를 추출하는 중입니다. 끝난 뒤 다시 시도해주세요. | 추출 Job이 `PENDING`·`RUNNING`(기존 코드) |

- 위 표의 위에서 아래 순서로 검사하고 처음 걸린 오류 하나를 돌려준다. 409이면 아무것도 지우지 않는다.
- 그 글의 청크, 출처, 연관, 파일 기록, 추출 Job, 색인 Job을 한 트랜잭션에서 지운다. 순서와 잠금은 [데이터 모델](../database/postgresql/01-data-model.md) 6절을 따른다.
- 같은 원본(`storage_key`)을 다른 글이 쓰면 원본 파일은 남긴다. 복제본에서 계속 열린다.
- 이 글을 복제한 글은 남기고 `source_post_id`만 비운다.
- 원본 파일은 커밋 뒤 지운다. 지우지 못해도 `204`이며 서버에 WARN 로그(`storage_key`만)를 남긴다. 남은 파일을 다시 지우는 기능은 없다.
- 그 글의 ES 문서는 [색인과 발행](03-indexing-and-publication.md) 7절대로 정리한다. 지운 글은 활성 글이 아니므로 정리 전에도 검색에 쓰이지 않는다.
- 같은 요청을 다시 보내면 404 `POST_DELETE_FAILED`다. 지운 글의 다른 API는 기존 404(`POST_NOT_FOUND`, `INDEXING_JOB_NOT_FOUND` 등)다.

### 발행과 색인 Job의 계약

| API | 성공 | 오류 |
|---|---|---|
| `POST /api/posts/{id}/publish` | `202` + Job | 400 `INVALID_INPUT`, 404 `POST_NOT_FOUND`, 409 `POST_NOT_PUBLISHABLE`, 409 `INDEXING_JOB_IN_PROGRESS` |
| `GET /api/jobs/{id}` | `200` + Job | 404 `INDEXING_JOB_NOT_FOUND` |
| `GET /api/posts/{id}/indexing-jobs` | `200` + Job 목록. 없으면 빈 목록 | 404 `POST_NOT_FOUND` |
| `POST /api/jobs/{id}/retry` | `202` + Job | 404 `INDEXING_JOB_NOT_FOUND`, 409 `INDEXING_JOB_NOT_FAILED`, 409 `INDEXING_JOB_IN_PROGRESS`, 409 `POST_NOT_PUBLISHABLE` |

- `POST_NOT_PUBLISHABLE`: 글이 `APPROVED`나 `ARCHIVED`가 아니다. `INDEXING_JOB_IN_PROGRESS`: 같은 게시판에 진행 중인 Job이 있다.
- 발행 요청은 헤더 `Idempotency-Key`(1~100자)가 필수다. 없거나 길이가 틀리면 400이다.

```json
{ "data": { "jobId": 11, "postId": 3, "state": "RUNNING", "attempt": 1, "total": 42, "processed": 8, "error": null } }
```

- `total`은 본문이 있는 청크 수, `processed`는 ES 저장까지 끝난 청크 수다.
- `error`는 화면에 그대로 보여줄 한국어 문장이다. 규정 본문은 넣지 않고 청크 제목은 넣을 수 있다. 청크 제목은 50자까지, 5개까지 적고 나머지는 개수로 적는다.

```text
임베딩 모델의 입력 한도를 넘는 청크가 있습니다: 제12조(경조사 휴가) 외 2개. 글을 복제해 청크를 나눈 뒤 다시 승인하고 발행해주세요.
```

발행 요청은 한 트랜잭션에서 다음 순서로 처리한다.

1. 게시판 행을 잠근다.
2. 같은 글과 같은 키의 Job이 있으면 상태와 관계없이 그 Job을 돌려준다. 발행이 끝난 뒤 같은 요청이 다시 와도 409가 아니다.
3. 글 상태를 검사하고, 같은 게시판의 진행 중 Job을 검사한다.
4. Job을 만든다.

재시도도 게시판 행을 잠그고 3의 검사를 한다.

## 3. 내부 계약 (HTTP API 아님)

업무와 AI를 한 프로젝트로 구현하므로 기술서의 내부 API는 프로세스 안의 호출로 바뀐다. 지켜야 할 검증 규칙은 그대로다.

| 기술서의 내부 API | 유지할 규칙 |
|---|---|
| `/internal/jobs/claim`, heartbeat | lease/fence/고정 모델 profile |
| `/internal/posts/{id}/chunks` | 승인 글 전체 청크 및 출처. 작업 소유권 검증 |
| `/internal/jobs/{id}/ready` | 색인 건수·ID 검증·fence. 업무 영역이 발행 트랜잭션 수행 |
| `/internal/search-scope` | 허용 boardId + activePostId 목록을 서버가 계산 |
| `/internal/ai/chat` | 요청 ID, 제한 history 전달 |

## 4. 답변 응답

`data`에 담기는 본문 예시(가상의 규정):

```json
{
  "requestId": "REQ-100",
  "status": "ANSWERED",
  "answer": "연차휴가 신청은 사용 3일 전입니다. [S1]",
  "citations": [
    {
      "id": "S1",
      "boardId": "B01",
      "postId": "P003",
      "chunkId": "C025",
      "fileId": "F02",
      "clause": "제25조",
      "page": 12,
      "effectiveFrom": "2026-01-01"
    }
  ]
}
```

| 상태 | 의미 |
|---|---|
| `ANSWERED` | 근거 기반 답변 |
| `NO_EVIDENCE` | 근거 부족. Qwen을 호출하지 않고 반환할 수 있다. 담당 부서 문의 안내 |
| `CONFLICT` | 근거 상충. 추측하지 않고 담당 부서 문의 안내 |

- 유보 응답에 가짜 출처를 넣지 않는다.
- 답변 원문은 영구 DB에 저장하지 않는다.
- 명확화 질문을 돌려줄 때의 상태 값은 기술서에 없다(Q-10).

## 5. SSE

- POST SSE이므로 클라이언트는 `fetch` + `ReadableStream`을 쓴다.
- MVP는 검증이 끝난 최종 답변(final)을 반환한다. 필요하면 meta/progress event를 추가한다.
- 취소하면 AI upstream 호출도 중단한다.

## 6. 외부 엔진 호출

ES 요청은 [database/elasticsearch/01-index](../database/elasticsearch/01-index.md), Ollama 요청은 [ai/ollama/01-models](../ai/ollama/01-models.md)를 따른다.
