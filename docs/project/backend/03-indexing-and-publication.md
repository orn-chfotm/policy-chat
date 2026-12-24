# 색인과 발행

> 근거: 기술서 v6.0 §10, §13, §14, §15 · 변경: [overview/03-decisions](../overview/03-decisions.md) D-02, D-05, D-08, D-24

## 1. 원칙

- ES에 올리는 대상은 게시판의 글 중 **관리자가 선택해 발행한 게시글**이다. 승인만 된 글이나 선택하지 않은 글은 올리지 않는다.
- 한 게시판(예: 복지규정)에 여러 글이 있어도 **발행 상태인 글은 하나**다.
- 발행할 글의 검색 가능한 청크를 **모두** 배치 임베딩하고 **모두** 색인한다. 다른 게시판의 색인은 건드리지 않는다.
- 색인할 때 Qwen을 호출하지 않는다.
- 신규 글의 색인이 검증된 뒤에만 `active_post_id`를 전환한다. 실패하면 기존 활성 글을 유지한다.

## 2. 처리 순서

| # | 주체 | 동작 |
|---|---|---|
| 1 | 관리자 → 업무 영역 | 승인·발행 요청 |
| 2 | 업무 영역 | 승인 글 동결, Job 생성 |
| 3 | 업무 영역 → 관리자 | `202` + jobId |
| 4 | AI Worker → 업무 영역 | Job claim/lease |
| 5 | 업무 영역 → AI Worker | 승인 글 전체 청크 |
| 6~7 | AI Worker ↔ BGE-M3 | 본문·경로 batch 전송, 임베딩 배열 수신 |
| 8 | AI Worker → ES | postId 전체 Bulk |
| 9 | ES → AI Worker | item별 결과, 검색 검증 |
| 10 | AI Worker → 업무 영역 | ready(fence, 검증 결과) |
| 11 | 업무 영역 | `active_post_id` 전환 트랜잭션 |
| 12~13 | 관리자 ↔ 업무 영역 | 상태 polling, SUCCESS / FAILED |

## 3. 임베딩 입력

예시(가상의 규정):

```text
게시판: 복지규정
카테고리: 휴가규정 > 경조사 휴가
제목: 제12조 경조사 휴가
본문: 부모 사망 시 경조사 휴가 ...
```

대상 청크 유형은 [backend/02-post-and-chunking](02-post-and-chunking.md) 4절을 따른다.

## 4. 검증 (통과해야 발행)

- Bulk HTTP 200만 보지 않고 **item별 오류**를 검사한다.
- refresh 후 대상 postId의 expected ID 집합, 건수, 대표 검색, 벡터 차원을 검사한다.
- 모델 profile이 Job에 고정된 값과 같은지 확인한다. 다르면 중지한다.

## 5. 발행 트랜잭션 (업무 영역, 단일 DB TX)

1. board row를 lock한다.
2. 대상 글의 상태(`APPROVED` 또는 `ARCHIVED`)·소속, active job, lease/fence를 확인한다.
3. 다음을 함께 처리한다: `active_post_id` 변경, 신규 글 `PUBLISHED`, 기존 글 `ARCHIVED`, Job `SUCCESS`.

색인 실패나 DB commit 실패 시 기존 글 검색이 유지된다.

## 6. Worker와 복구

| 항목 | 규칙 |
|---|---|
| claim | `FOR UPDATE SKIP LOCKED` 등의 짧은 트랜잭션. 소유권 lease/heartbeat와 fence |
| 복구 | 만료된 작업은 재획득. 오류 item 점검, 일시적 오류는 제한 재시도 |
| 오래된 worker | ready를 거부한다. 게시판 포인터나 다른 글을 변경할 수 없다 |
| 재시도 | 수정 없는 같은 승인 글과 같은 모델로 멱등 재시도(`postId:chunkId` upsert) |
| 동시성 | 게시판별 활성 Job 최대 1개, bounded worker pool |

lease 시간, heartbeat 주기, 재시도 횟수는 기술서에 없다([overview/02-open-questions](../overview/02-open-questions.md) Q-14).

## 7. 정리와 복원

- ES에는 발행 중인 글의 청크만 둔다(D-24).
- 전환 후 이전 글의 ES 문서를 해당 `boardId + postId` 조건으로 삭제한다. 삭제 전에 활성 포인터를 다시 확인하고, 진행 중 요청의 grace와 이전 writer 종료를 확인한다.
- 정리에 실패하면 정리를 재시도한다. PostgreSQL 원본은 보존한다.
- 과거 글 재발행은 8절을 따른다.

## 8. 과거 글 재발행

기술서는 과거 글을 새 글로 복제해 발행하게 하지만, 이 프로젝트는 `ARCHIVED` 글을 그대로 다시 발행할 수 있다.

- 내용이 승인 때 동결돼 있으므로 다시 승인하지 않는다. 내용을 고쳐야 하면 새 글로 복제한다.
- ES 문서는 정리됐을 수 있으므로 신규 발행과 똑같이 전체를 임베딩·색인·검증한 뒤 포인터를 바꾼다. 기존 발행 글은 `ARCHIVED`가 된다.
- 이전 정리 작업이 재발행 중인 글의 색인을 지우지 않도록, 삭제 직전에 활성 포인터와 진행 중인 Job을 함께 확인한다.

## 9. 후속 최적화 (MVP 제외)

벡터 재사용은 병목을 실측한 뒤 `정규화 입력 + 모델 digest + 차원`을 키로 캐시한다. 이때도 새 ID의 전체 글 색인은 생략하지 않는다.
