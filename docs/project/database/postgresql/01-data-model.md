# PostgreSQL 데이터 모델

> 근거: 기술서 v6.0 §08, §09, §11, §14, §15

기술서가 정한 것은 테이블, 핵심 컬럼, 제약이다. 상태 값과 길이는 [결정 D-15](../../overview/03-decisions.md)를 따르고, 구현한 컬럼은 마이그레이션 SQL이 기준이다. `indexing_jobs`, `audit_logs`와 `post_chunk_sources.bbox`는 아직 만들지 않았다. 쓰는 기능을 만들 때 추가한다. `published_by`는 사용자 결정으로 추가했다([overview/03-decisions](../../overview/03-decisions.md) D-04). PK는 `Long` IDENTITY, 생성/수정 시각은 `BaseTimeEntity`로 공통 상속한다([Entity 규칙](../../../../policy-chat-backend/.claude/rules/persistence/02-entity.md)). 마이그레이션은 Flyway OSS의 SQL migrate를 쓴다.

## 1. 테이블

| 테이블 | 핵심 컬럼 및 제약 |
|---|---|
| `boards` | `board_id` PK, `name`, `active_post_id`(nullable), `status`. 활성 글은 같은 board 소속이어야 하는 FK |
| `posts` | `post_id` PK, `board_id` FK, `source_post_id`(nullable), `title`, `status`, `created_by/at`, `approved_by/at`, `published_by/at`, `updated_at`. 사용자 식별이 없는 동안 `*_by`는 비워 둔다(nullable) |
| `post_files` | `file_id` PK, `post_id` FK, `storage_key`, `original_name`, `mime`, `sha256`, `page_count`. 복제 시 불변 blob 공유 가능 |
| `post_chunks` | `chunk_id` PK, `post_id`, `parent_id`(nullable), `sort_order`, `type`, `title`, `content`, `clause_no`, `effective_from/to`. 트리 순환 방지 |
| `post_chunk_sources` | `chunk_id`, `file_id`(nullable), `page_start/end`, `bbox`, `source_kind`(`PDF`/`MANUAL`). 같은 post만 참조 |
| `chunk_relations` | `source_chunk_id`, `target_chunk_id`, `relation_type`(`COMMON`/`EXCEPTION`/`REFERENCE`). 같은 post 내 관계. 관리자가 청킹 화면에서 연결한다. 버전 관리 용도가 아니다 |
| `parse_jobs` | `job_id`, `post_id`, `file_id`, `state`, `attempt`, `error`. PDF 파싱 결과는 DRAFT에 반영 |
| `indexing_jobs` | `job_id`, `board_id`, `post_id`, `idempotency_key`, `state`, `attempt`, `owner`, `lease_until`, `fence`, `model_profile`, `total/processed/error`, `requested_at` |
| `board_permissions` | `board_id`, `subject`, `permission`. 사용자 식별을 도입할 때 만든다 |
| `audit_logs` | 행위자/대상/시간/결과. 원문·질문 본문은 저장하지 않음 |

## 2. 상태 값

### `posts.status`

```text
DRAFT ──승인──▶ APPROVED ──색인 성공·활성──▶ PUBLISHED ──다른 글 발행──▶ ARCHIVED
                                                   ▲                            │
                                                   └────────── 재발행 ──────────┘
```

| 상태 | 규칙 |
|---|---|
| `DRAFT` | 작성·복제·편집. 이 상태에서만 수정할 수 있다 |
| `APPROVED` | 내용 동결 |
| `PUBLISHED` | 색인 성공·활성. 게시판별 1개 또는 없음 |
| `ARCHIVED` | 과거 글 보존. 내용을 고치지 않고 다시 발행할 수 있다 |

### `indexing_jobs.state`

```text
QUEUED → RUNNING → VERIFYING → SUCCESS 또는 FAILED
```

`FAILED`는 기존 `PUBLISHED` 글에 영향을 주지 않는다. 색인 작업 상태와 게시글 상태는 서로 다른 개념이다.

### `boards.status`

`ACTIVE` / `INACTIVE`. 챗봇 검색에는 영향을 주지 않는다.

### `parse_jobs.state`

```text
PENDING → RUNNING → SUCCEEDED 또는 FAILED
```

서버가 멈춰 `RUNNING`으로 남은 작업은 다시 시작할 때 `PENDING`으로 되돌린다.

### `post_chunks.type`

`GROUP` / `CONTENT` / `COMMON_RULE` / `EXCEPTION` / `TABLE`

## 3. 필수 정합성

1. `board_id + post_id`, `post_id + chunk_id` 소속 관계를 검증한다. 게시글과 청크의 소속이 섞이면 안 된다.
2. `active_post_id`는 승인되고 색인에 성공한 글만 가리킬 수 있다.
3. 게시판별 활성 Job은 최대 1개다. 부분 UNIQUE 또는 같은 효과의 제약으로 보장한다.
4. 같은 글의 중복 발행 요청은 idempotency key로 처리한다.
5. 청크의 부모는 같은 글 안에 있어야 하고 순환할 수 없다.
6. 승인 전 동시 편집은 `updated_at` 조건으로 충돌을 감지한다.

## 4. 복제 규칙

- 새 `post_id`와 모든 새 `chunk_id`를 발급한다.
- 부모 ID·관계·출처 연결을 새 ID로 재매핑한다.
- `source_post_id`는 선택적으로 기록한다.
- 원본 blob은 불변 `storage_key`로 공유할 수 있다. `post_files` 행은 새로 만들어 연결한다.
- 다른 글의 원본·청크를 수정하거나 삭제하지 않는다. 복제 후 이전 글의 변경은 새 글에 반영되지 않는다.

## 5. 만들지 않는 테이블

version, revision, delta, generation 관련 테이블과 청크 변경 이력 테이블은 두지 않는다([overview/01-overview](../../overview/01-overview.md) 3절).
