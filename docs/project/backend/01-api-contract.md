# API 계약

> 근거: 기술서 v6.0 §15, §16, §21, §22, §23 · 변경: [overview/03-decisions](../overview/03-decisions.md) D-02, D-04, D-08, D-10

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
| `POST /api/posts/{id}/files` | PDF 업로드(multipart `files`, 여러 개) 및 파싱 job. `202`. 파일당 20MB·300페이지, 게시글당 10개 |
| `GET /api/posts/{id}/parse-jobs` | 파일별 파싱 상태와 오류 **(추가)** |
| `POST /api/posts/{postId}/parse-jobs/{jobId}/retry` | `FAILED` 파싱 Job 재시도. `202` **(추가)** |
| `DELETE /api/posts/{postId}/files/{fileId}` | DRAFT의 파일과 파싱 Job 삭제. `204` **(추가)** |
| `GET /api/posts/{postId}/files/{fileId}` | 파일 원본. 게시글 소속·권한 재검증 |
| `PUT /api/posts/{id}/chunks` | DRAFT 계층 편집·직접 입력·청크 관계. 순환·소속·동시편집 검사 |
| `POST /api/posts/{id}/approve` | 검수 완료 및 내용 동결. 파싱 작업 완료, 유효성 검사, 동시편집 검사 필수 |
| `POST /api/posts/{id}/publish` | 승인된 글(`APPROVED`) 또는 과거 글(`ARCHIVED`)의 전체 색인 요청. `Idempotency-Key`, `202` + jobId |
| `GET /api/jobs/{id}` | `QUEUED`/`RUNNING`/`VERIFYING`/`SUCCESS`/`FAILED`, 진행률 |
| `POST /api/jobs/{id}/retry` | `FAILED` 색인 Job을 다시 `QUEUED`로 **(추가)** |
| `POST /api/chat/query` | 질문, 제한 history. 출처 포함 응답 또는 SSE |

**(추가)**는 기술서 API 표에 없어 사용자 결정으로 더한 것이다. 경로는 초안이며 구현 전에 확정한다. 권한 관리 API는 대상 사용자가 없으므로 사용자 식별을 도입할 때 만든다.

### 구현한 API의 계약

발행·Job·채팅을 뺀 위 API를 구현했다. 필드와 상태별 오류 코드는 로컬의 `/swagger-ui.html`에서 확인한다. 필드만으로 알 수 없는 규칙은 다음과 같다.

- 청크 저장은 트리 전체를 보낸다. 요청에 없는 청크와 연결은 삭제한다. 순서는 목록 순서를 따른다.
- 청크는 `key`로 가리킨다(`parentKey`, `sourceKey`, `targetKey`). 새 청크는 `id`가 없어도 부모나 연관 대상이 될 수 있다.
- 조회에서 받은 `updatedAt`을 그대로 보낸다. 그 사이 다른 저장이나 텍스트 추출로 글이 바뀌었으면 409 `POST_EDIT_CONFLICT`다.
- 승인도 본문 `{ "updatedAt": ... }`을 받아 같은 검사를 한다(D-25). `updatedAt`이 없으면 400이다. 관리자가 보지 못한 내용이 동결되지 않게 한다.
- 제목 수정도 `updatedAt`을 검사한다. 열어 둔 편집기는 응답의 새 `updatedAt`으로 이어서 저장한다.
- 파일은 그 파일을 출처로 쓰는 청크가 있거나 추출이 끝나지 않았으면 지울 수 없다. 복제한 글이 같은 원본을 쓰면 저장된 원본은 남긴다.
- 승인과 복제는 대기·진행 중인 추출 작업이 있으면 409다. 실패한 작업은 막지 않는다. 관리자가 직접 입력해 채울 수 있다.
- 승인하려면 본문이 있는 청크가 하나 이상 있어야 하고, `GROUP`이 아닌 청크의 본문이 비어 있으면 안 된다.

### 발행 요청 규칙

- 게시글 상태(`APPROVED`·`ARCHIVED`), 게시판별 활성 Job 여부를 검증한다.
- Job 생성은 DB 트랜잭션으로 한다. 같은 idempotency key로 중복 생성하지 않는다.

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
