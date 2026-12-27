# 게시글 전체 삭제와 복제 확인창 요구사항

- task: `post-delete` / 통합 브랜치: `develop-post-delete` (develop 293905d에서 생성, 색인 작업 병합 후)
- design: `none` (PL 지시서에 `design: none`을 적는다. 4절 스텝 판단 참고)
- 상태: 기획 확인 대기. 미결 사항(6절)에 사용자 답이 필요하다. CTO 분석(5절)은 답과 별도로 시작할 수 있다. PL은 CTO 제안이 승인될 때까지 시작하지 않는다.
- 근거: 사용자 요청과 결정(2026-12-26~27), D-08·D-24·D-28·D-30·D-31, [API 계약](../../project/backend/01-api-contract.md), [색인과 발행](../../project/backend/03-indexing-and-publication.md), [데이터 모델](../../project/database/postgresql/01-data-model.md), [관리자 웹](../../project/frontend/01-admin.md), BE 규칙 `persistence/01-repository.md` 6절, `exception/01-exception.md`
- 확인한 코드: `V1__create_board_post_chunk.sql`, `V2__create_indexing_tables.sql`, `PostService`, `ParseJobService.removeFile`, `ParsingService.removeFile`, `PostFileStorage`, `PostFileRepository.existsByStorageKey`, `IndexingExecutionService`(잠금 순서 주석), FE `PostList.view.tsx`, `PostCopyButton.view.tsx`, `shared/ui/ConfirmDialog.view.tsx`(있음)

## 1. 무엇을, 왜

1. 게시글 전체 삭제. 지금은 청크를 하나씩 지우는 기능만 있어서, 잘못 만든 글이나 필요 없어진 글을 정리할 방법이 없다. 완전 삭제(hard delete)로 지우고, 발행 중인 글과 색인이 진행 중인 글은 지우지 못하게 막는다.
2. 복제 버튼에 확인창 추가. 지금은 버튼을 누르면 바로 새 글이 만들어진다. 잘못 누르면 원하지 않은 DRAFT가 생긴다.

## 2. 현재 상태 (코드 확인 결과)

| 항목 | 현재 |
|---|---|
| 게시글을 참조하는 FK | `boards.active_post_id`(board_id, post_id), `posts.source_post_id → posts`, `post_files`, `post_chunks`, `post_chunk_sources`(chunk·file 경유), `chunk_relations`(chunk 경유), `parse_jobs`(file 경유), `indexing_jobs`(board_id, post_id), `index_cleanups`(board_id, post_id). 모두 `ON DELETE` 동작이 없다(기본 NO ACTION). 그래서 자식 행부터 지워야 한다 |
| 청크 부모 FK | `fk_post_chunks_parent`가 `deferrable initially deferred`다. 같은 트랜잭션에서 지우면 문제없다 |
| PDF 원본 공유 | 복제할 때 `PostFile.copy`가 같은 `storage_key`(UUID)와 `sha256`로 새 `post_files` 행을 만든다. 저장 파일 하나를 여러 글이 같이 쓴다. `storage_key`가 공유 여부의 기준이다(같은 내용을 따로 올리면 `sha256`은 같아도 `storage_key`가 달라 별개 파일이다) |
| 파일 단건 삭제의 선례 | `ParseJobService.removeFile`(트랜잭션)이 행을 지우고 flush한 뒤 `existsByStorageKey`로 다른 참조가 있는지 보고, 없으면 key를 돌려준다. `ParsingService`가 커밋 뒤에 `PostFileStorage.delete`를 부른다. `delete`가 `IOException`을 `UncheckedIOException`으로 던지므로, 지금은 커밋 뒤 파일 삭제가 실패하면 DB는 지워졌는데 응답이 500이 된다 |
| 잠금 순서 | 게시판 → 작업 → 게시글 → 정리 기록(`IndexingExecutionService` 주석, 색인 리뷰 기록). 복제는 게시글만 잠근다 |
| 검색 범위 | 활성 글(`active_post_id`)만 검색한다(ai/rag/01-query). 삭제한 글은 활성 글이 될 수 없으므로 ES에 문서가 남아도 답변에는 쓰이지 않는다. 다만 D-24("ES에는 발행 중인 글의 청크만 둔다")에는 어긋난다 |
| ES에 문서가 남아 있을 수 있는 글 | (a) 다른 글 발행으로 `ARCHIVED`가 된 뒤 5분 안이거나 ES 정리에 실패해 다시 시도하는 중인 글, (b) 색인이 최종 실패해 일부 문서가 올라간 `APPROVED`·`ARCHIVED` 글. 둘 다 `index_cleanups`에 기록이 있다 |
| 화면 | 게시글 목록(`PostListView`)은 `/boards/{boardId}`와 `/reviews`가 함께 쓴다. 행마다 복제 버튼이 있다. 공통 확인창 `ConfirmDialog`가 이미 있다 |

## 3. 범위

### 포함

- 게시글 삭제 API(BE)와 삭제 버튼·확인창·오류 알림(FE)
- 관련 행 전체 삭제: 청크, 청크 관계, 출처, 파일 기록, parse Job, indexing Job, 정리 기록
- 다른 글이 쓰지 않는 PDF 원본 파일 삭제(커밋 뒤)
- 그 글의 ES 잔여 문서 처리(방식은 CTO가 제안하고 사용자가 승인한다. 5절 C-3)
- 복제 버튼 확인창(FE만. API는 바뀌지 않는다)

### 범위 밖

| 항목 | 이유 |
|---|---|
| 게시판 삭제 | 요청에 없다 |
| 휴지통·복원(soft delete) | 사용자가 완전 삭제로 정했다 |
| 여러 글 한꺼번에 삭제 | 요청에 없다 |
| 발행 내리기(발행 중인 글을 내린 뒤 삭제) | 발행 중인 글은 409로 막기로 했다. 발행 내리기 기능은 문서에 없다 |
| 감사 로그(`audit_logs`) | 사용자 식별이 없다(D-03). 테이블도 없다 |
| 남은 파일·ES 문서를 주기적으로 찾아 지우는 작업 | 커밋 뒤 정리가 실패한 경우에 대비하는 별도 작업이다. 필요하면 따로 정한다 |

## 4. 수용 기준

### 삭제 API (BE)

경로·코드 이름은 CTO가 계약에 확정한다. 아래 표의 이름은 제안이다.

| # | 기준 |
|---|---|
| B-1 | `DELETE /api/posts/{id}`(제안)가 성공하면 `204`다. 지운 뒤 `GET /api/posts/{id}`는 404 `POST_NOT_FOUND`다 |
| B-2 | 게시판의 `active_post_id`가 가리키는 글이면 409이고 아무것도 지우지 않는다 |
| B-3 | 그 글의 색인 Job이 `QUEUED`·`RUNNING`·`VERIFYING`이면 409이고 아무것도 지우지 않는다 |
| B-4 | `DRAFT`, `APPROVED`(색인 실패 포함), `ARCHIVED`인 글은 위 두 조건에 걸리지 않으면 지울 수 있다 |
| B-5 | 없는 글(원래 없던 id, 이미 지운 id)이면 404 `POST_DELETE_FAILED`, message "이미 삭제된 게시글입니다."(D-31). 같은 요청을 두 번 보내면 두 번째가 이 응답이다 |
| B-6 | 성공하면 그 글의 `post_chunks`, `post_chunk_sources`, `chunk_relations`, `post_files`, `parse_jobs`, `indexing_jobs`, `index_cleanups` 행이 0건이다. 다른 글의 행은 그대로다(같은 게시판의 다른 글, 그 글의 복제본 포함) |
| B-7 | 그 글을 `source_post_id`로 가리키는 복제본이 있어도 삭제에 성공하고, 복제본의 글·청크·파일은 그대로다. 복제본의 `source_post_id` 처리는 6절 Q-3의 답을 따른다 |
| B-8 | 이 글만 쓰는 PDF 원본 파일은 커밋 뒤 저장소에서 지워진다. 복제본이 같은 `storage_key`를 쓰면 파일은 남고 복제본에서 계속 열린다(`GET /api/posts/{copyId}/files/{fileId}` 200) |
| B-9 | 커밋 뒤 파일(또는 ES) 정리가 실패해도 DB 삭제는 되돌리지 않는다. 응답과 기록 방식은 CTO 제안(C-4)을 따른다 |
| B-10 | ES에 그 글의 문서가 남아 있던 경우의 결과는 CTO 제안(C-3)을 따른다. 어느 방식이든 삭제한 글의 문서는 검색 결과에 나오지 않는다 |
| B-11 | 동시성: 삭제와 같은 게시판의 발행 요청·Job 재시도·발행 전환·게시판 상태 변경이 겹쳐도, 삭제된 글이 활성 글이 되거나 그 글의 Job이 새로 만들어지지 않는다. 먼저 잠근 쪽이 끝난 뒤 다른 쪽이 실행되고, 나중 쪽은 계약된 오류(404·409)를 받는다. 교착 없이 끝난다 |
| B-12 | 동시성: 삭제와 그 글의 복제가 겹치면, 복제가 먼저면 복제본이 온전히 남고 공유 파일도 남는다. 삭제가 먼저면 복제는 404 `POST_NOT_FOUND`다 |
| B-13 | 파싱 Job이 `PENDING`·`RUNNING`인 글의 처리는 6절 Q-2의 답을 따른다 |
| B-14 | Swagger에 성공·오류 응답을 적고, API 계약 문서와 같다 |

### 화면 (FE)

| # | 기준 |
|---|---|
| F-1 | 삭제 버튼 위치는 6절 Q-1의 답을 따른다(PM 제안: 게시글 목록 각 행, 복제 버튼 옆) |
| F-2 | 삭제 버튼을 누르면 확인창이 먼저 뜬다. 취소하면 요청하지 않는다. 문구는 6절 Q-4의 답을 따른다 |
| F-3 | 확인하면 삭제를 요청하고, 성공하면 `router.refresh()`로 목록을 다시 그린다. 편집 화면에서 지웠다면 그 게시판 목록으로 이동한다(편집 화면에 버튼을 둘 경우) |
| F-4 | 404 `POST_DELETE_FAILED`와 409는 응답의 `message`를 공통 오류 알림(`notify`)으로 보인다. 분기는 `code`로 한다 |
| F-5 | 발행 중인 글의 삭제 버튼 표시 방식은 6절 Q-5의 답을 따른다. 어느 경우든 최종 판단은 서버의 409다 |
| F-6 | 요청 중에는 버튼을 비활성화하고 연속 클릭으로 두 번 보내지 않는다(`useRequest`) |
| F-7 | 복제 버튼을 누르면 확인창이 먼저 뜬다. 제목 "'<제목>' 글을 새 게시글로 복제할까요?", 설명 "제목, 파일, 청크를 그대로 가진 작성 중 글을 만들고 편집 화면으로 이동합니다. 원본 글은 바뀌지 않습니다.", 확인 버튼 "복제". 취소하면 요청하지 않는다. 확인하면 지금처럼 복제 후 편집 화면으로 이동한다 |
| F-8 | 복제 버튼이 있는 모든 위치(`/boards/{boardId}`, `/reviews`, 그 밖에 `PostCopyButtonView`를 쓰는 곳)에 같은 확인창이 적용된다 |
| F-9 | 색인 Job 감시기(sessionStorage)가 지운 글의 Job을 조회해 404를 받아도 화면이 깨지지 않고 감시를 멈춘다(진행 중 Job은 지울 수 없으므로 끝난 Job만 해당) |

## 5. CTO가 확정·수정할 항목

`docs/project/`는 보호 경로라 CTO가 제안하고 사용자가 승인한 뒤 반영한다.

### 기술 결정 (제안 필요)

| # | 항목 | PM이 확인한 내용 / 선택지 |
|---|---|---|
| C-1 | 도메인 의존 방향 | 삭제에는 `post`(글·청크·파일), `parsing`(`parse_jobs`), `indexing`(`indexing_jobs`·`index_cleanups`·진행 중 Job 검사·ES) 데이터가 모두 필요하다. `post`는 `parsing`·`indexing`을 import할 수 없다. 선례(`ParsingStatusChecker`: `post`가 선언하고 `parsing`이 구현)처럼 `post`가 interface를 선언하고 아래 도메인이 구현할지, 다른 위치에서 조립할지. API를 받는 controller의 도메인도 정한다 |
| C-2 | 잠금 순서와 트랜잭션 | 제안 순서: 게시판 id 조회(Entity를 올리지 않는 `getBoardId`) → 게시판 잠금 → 활성 글 검사 → 그 글의 진행 중 Job 검사 → 게시글 잠금(없으면 `POST_DELETE_FAILED`) → 자식 행 삭제 → 정리 기록 멱등 삭제 → 게시글 삭제. 기존 순서 board → job → post → cleanup과 맞다. 발행 요청·재시도·전환·게시판 상태 변경은 모두 게시판을 먼저 잠그므로 직렬화된다. 확인할 점: ① 복제는 게시글만 잠그고(`FOR NO KEY UPDATE`) 새 글 insert가 게시판에 `FOR KEY SHARE`를 건다. 삭제의 게시판 잠금(`FOR NO KEY UPDATE`)과 충돌하지 않아 교착은 없다고 보이나 테스트로 확인한다 ② 마지막 `DELETE FROM posts`는 `FOR UPDATE` 수준이다 ③ 색인 Worker의 claim은 게시판을 잠그지 않지만 대상 글의 Job이 진행 중이 아님을 확인했으므로 그 글의 Job을 가져가지 않는다 ④ ES 정리 Worker가 같은 정리 기록을 동시에 지울 수 있으므로 정리 기록 삭제는 기존 `deleteByPostId`(멱등)를 쓴다 |
| C-3 | ES 잔여 문서 | 2절의 (a)(b) 글은 ES 문서와 `index_cleanups` 기록이 있다. 정리 기록을 FK 때문에 함께 지우면 ES 문서가 고아가 된다(검색에는 안 나오지만 D-24에 어긋남). 선택지: ⓐ `index_cleanups`의 `posts` FK를 없애는 마이그레이션을 하고 정리 기록을 남겨 기존 정리 Worker가 지우게 한다(정리 Worker가 글이 없을 때도 동작하는지 확인) ⓑ 커밋 뒤 `boardId`+`postId`로 ES 문서를 바로 지운다(실패 시 고아) ⓒ 정리 기록이 있으면 409로 막는다(실패 재시도 중인 글은 계속 못 지움). PM 의견: ⓐ가 기존 재시도 구조를 재사용해 유실이 없다. 결정은 CTO 제안과 사용자 승인으로 한다 |
| C-4 | 커밋 뒤 파일 삭제 실패 | 선례는 실패 시 500이다(2절). 삭제는 DB가 기준이므로 204로 응답하고 실패는 WARN 로그(파일 key만, 본문 없음)로 남길지, 500으로 둘지. 남은 파일을 다시 지우는 수단은 범위 밖으로 둔다 |
| C-5 | 공유 파일 판단 | `storage_key` 기준. 같은 트랜잭션에서 `post_files`를 지우고 flush한 뒤 `existsByStorageKey`로 남은 참조를 본다(선례와 같다). 원본과 복제본을 동시에 지우면 서로의 행이 보여 둘 다 파일을 남길 수 있다. 파일이 남는 쪽(유출)이고 지워지는 쪽(유실)이 아니므로 허용할지 확인 |
| C-6 | `source_post_id` FK | 6절 Q-3의 답에 따라 ① 같은 트랜잭션에서 복제본의 `source_post_id`를 null로 바꾸는 벌크 update(D-30의 벌크 수정) 또는 ② `ON DELETE SET NULL` 마이그레이션. 원본 글 잠금 뒤에 실행해야 동시에 커밋된 복제본도 처리된다 |
| C-7 | 오류 코드 | 404 `POST_DELETE_FAILED`("이미 삭제된 게시글입니다.")는 사용자 결정이다. 409 두 가지(발행 중, 색인 진행 중)와 Q-2를 막기로 하면 파싱 진행 중의 코드·문구를 정한다. 기존 `INDEXING_JOB_IN_PROGRESS`("같은 게시판에 진행 중인 Job")·`POST_PARSING_IN_PROGRESS`를 재사용할지 새 코드를 만들지 |

### 문서 수정 대상

| 문서 | 고칠 내용 |
|---|---|
| `overview/03-decisions.md` | 새 결정 추가: 게시글 완전 삭제와 대상 제한(발행 중·색인 진행 중 409, 나머지 허용, 관련 행·미공유 원본 삭제), 과거 글 삭제 시 재발행 후보가 사라지는 것을 허용함(D-08과의 관계), 복제·삭제 확인창 |
| `backend/01-api-contract.md` | 2절 API 표에 `DELETE /api/posts/{id}` **(추가)**. "구현한 API의 계약"에 삭제 규칙(대상 제한, 지우는 행, 원본 공유 시 파일 유지, 복제본 처리, 커밋 뒤 정리와 실패 처리). D-31 표에 `POST_DELETE_FAILED` 행. 409 코드 |
| `database/postgresql/01-data-model.md` | 삭제 정책 절 신설(완전 삭제, 자식 행 삭제 순서, `source_post_id` 처리, `storage_key` 공유 확인, 커밋 뒤 파일 삭제). 2절 `posts.status` 상태도에 "삭제"(활성 글이 아니고 색인 진행 중이 아닐 때) 추가. 4절 복제 규칙의 "다른 글의 원본·청크를 삭제하지 않는다"와 공유 파일 유지 규칙의 연결. C-3 ⓐ나 C-6 ②를 고르면 마이그레이션과 1절 FK 설명 |
| `backend/03-indexing-and-publication.md` | 7절 정리에 삭제된 글의 ES 문서 처리(C-3). 8절 재발행에 "삭제한 과거 글은 다시 발행할 수 없다" |
| `backend/02-post-and-chunking.md` | 2절 단계별 규칙에 삭제 단계(선택. CTO 판단) |
| `frontend/01-admin.md` | 1절 기능 표에 삭제, 2절 `/boards/{boardId}` "게시글 목록, 추가, 복제, 삭제"(Q-1에 따라 `/reviews`·편집 화면). 복제·삭제 전 확인창과 복제 확인 문구 |
| `quality/02-test.md` | 필요하면 삭제·동시성 시나리오 추가(CTO 판단) |

`docs/README.md`의 문서 목록은 바뀌지 않는다(새 문서 없음).

## 6. 사용자에게 확인할 미결 사항

| # | 질문 | PM 제안(확정 아님) |
|---|---|---|
| Q-1 | 삭제 버튼을 어디에 둘까요? 게시글 목록은 `/boards/{boardId}`와 `/reviews`(모든 게시판의 작성 중 글)가 같은 컴포넌트를 씁니다. 편집 화면(`/posts/{postId}`)에도 둘까요? | 게시글 목록 각 행, 복제 버튼 옆. 두 목록 모두에 나타남. 편집 화면에는 두지 않음 |
| Q-2 | 텍스트 추출(파싱)이 대기·진행 중인 작성 중 글도 지울 수 있게 할까요? 요청에는 색인 진행 중만 막는다고 되어 있습니다. 추출 중에 지우면 추출 작업이 실패로 끝나며 오류 로그가 남습니다 | 승인·복제·파일 삭제와 같게 409로 막음(추출이 끝나거나 실패한 뒤 삭제) |
| Q-3 | 이 글을 복제해 만든 글이 있으면 어떻게 할까요? (복제본은 원본을 `source_post_id`로 가리킵니다. 화면에는 표시하지 않습니다) | 복제본은 그대로 두고 원본 표시(`source_post_id`)만 비움. 다른 선택지: 복제본이 있으면 삭제를 막음 |
| Q-4 | 삭제 확인창 문구를 정해주세요 | 제목 "'<제목>' 글을 삭제할까요?", 설명 "청크, 파일, 발행 기록을 모두 지우며 되돌릴 수 없습니다.", 과거 글이면 "이 글로 다시 발행할 수 없게 됩니다."를 덧붙임, 확인 버튼 "삭제"(위험 색) |
| Q-5 | 발행 중인 글의 삭제 버튼은 어떻게 보일까요? 목록에는 색인 진행 여부가 없어 그 경우는 서버 409 알림으로만 알 수 있습니다 | 발행 중인 글은 버튼을 비활성화하고 "발행 중인 글은 삭제할 수 없습니다" 안내. 색인 진행 중은 409 알림 |
| Q-6 | 커밋 뒤 파일이나 ES 정리가 실패하면 관리자에게 알릴까요? (C-4) | 알리지 않고 성공(204)으로 처리, 서버 로그만 남김 |

## 7. 스텝 판단

| 스텝 | 실행 | 사유 |
|---|---|---|
| Design | 스킵 | 새 화면이 아니다. 기존 목록 행에 복제 버튼과 같은 모양의 버튼 하나를 더하고, 이미 있는 `ConfirmDialog`를 쓴다. 레이아웃·정보 위계·상호작용 방식이 바뀌지 않는다. Q-1에서 편집 화면 배치를 고르고 그 화면 구조가 바뀌면 다시 판단한다 |
| CTO | 실행 | 새 API 계약, 삭제 정책·FK(마이그레이션 가능), 도메인 의존 방향, ES 정리 방식, 보호 문서(`docs/project/`) 수정 |
| PL | 실행 | BE·FE 구현. 색인 Job·정리 기록과 겹치는 동시성(필수 리뷰 대상 "발행 전환·색인 Job"), 마이그레이션 가능성이 있어 간소화 경로를 쓰지 않는다. BE 삭제는 `test-first: test` 권장, FE는 `integrated` |
| Reviewer | 실행 | 항상. 통합 최종본에 호출 |

## 8. 태스크 목록

| # | 태스크 | 의존 | 상태 |
|---|---|---|---|
| T-1 | 사용자 답(Q-1~Q-6) | - | 대기 |
| T-2 | CTO: C-1~C-7 결정 제안, 5절 문서 수정 제안 | T-1의 Q-2·Q-3·Q-6(C-3~C-5 분석은 먼저 시작 가능) | 대기 |
| T-3 | 사용자: CTO 제안 승인 | T-2 | 대기 |
| T-4 | PL·PA: BE 삭제 API(테스트 먼저, 동시성 테스트 포함) | T-3 | 대기 |
| T-5 | PL·PA: FE 삭제 버튼·확인창·오류 알림 | T-3(계약 확정) | 대기 |
| T-6 | PL·PA: FE 복제 확인창 | 없음(문구 확정, API 변경 없음). T-5와 같은 파일(`PostList.view.tsx` 근처)을 만지므로 PL이 같은 PA에 묶거나 순서를 정한다 | 대기 |
| T-7 | PL 통합, 로컬 실행 확인(삭제 성공·404·409, 공유 파일 유지) | T-4~T-6 | 대기 |
| T-8 | Reviewer | T-7 | 대기 |
| T-9 | 사용자 검수(확인창, 알림 표시) 후 `develop` 병합 | T-8 | 대기 |

## 9. 진행 기록

| 시각(KST) | 역할 | 구간 | 내용 |
|---|---|---|---|
| 2026-12-27 미측정 | PM | 기획 | 요구사항·수용 기준·미결 사항 정리. 사용자 답 대기 |

## 8. 사용자 답 반영 (2026-12-27, 메인 세션 추가)

이 문서의 제안과 실제 결정이 다른 곳은 아래가 우선한다.

- Q-1: 목록 행(복제 옆)과 글 편집 화면 두 곳. 편집 화면 배치는 Design을 실행해 A안(헤더 복제 버튼 옆)을 채택했다(`docs/artifacts/design/post-delete/selection.json`). 7절의 Design 스킵과 `design: none`은 `design: post-delete`로 바뀐다.
- Q-2: 추출 대기·진행 중 409. Q-3: 복제본은 두고 `source_post_id`만 비운다(DB `ON DELETE SET NULL`). Q-4: PM 제안 문구, 확인 버튼은 위험 표시. Q-5: 비활성화 + 안내. Q-6: 알리지 않음(204 + 서버 로그).
- 편집 화면에서 삭제하면 그 글의 게시판 목록으로 이동한다.
- CTO 제안 6건 승인·적용(330a1cd).
