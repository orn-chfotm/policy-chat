# 색인 정리 기록 멱등 삭제 수정 보고

- 근거: [R4 수정 보고](2026-12-26-indexing-r4-fix.md) 1절 "동시 삭제 (F)"에 대한 사용자 결정 (b)(2026-12-26). 규칙은 `policy-chat-backend/.claude/rules/persistence/01-repository.md` 2절 예외(`41f3d4f`)를 따랐다. 같은 태스크·승인 범위라 기획을 재사용했다.
- 통합 브랜치는 `develop-indexing`이다. 시작 `41f3d4f`, 병합 `52aee29`, 보고 커밋은 이 문서다. push, `develop`·`main` 병합, `0df4838` 병합은 하지 않았다.

## 1. 작업과 결과

| 단위 | 브랜치·커밋 | test-first | hook 판정 |
|---|---|---|---|
| PA8: 정리 기록 삭제를 멱등 `@Query`로 변경 | `develop-indexing-PA8`, `3831987`(`test:`, red) → `a2208dd`(`fix:`) | integrated | PA ✅ 성공(19:24:08) |

- `IndexCleanupRepository.deleteByPostId`를 추가했다. `@Modifying(flushAutomatically = true, clearAutomatically = true)`과 JPQL delete를 쓰고, 규칙 예시대로 사유 주석을 달았다. `IndexingExecutionService`의 세 지점(`complete`, `prepareCleanup`, `finishCleanup`)을 바꿨다. `src/main`에는 `deleteById` 호출이 남지 않았다. Javadoc 두 곳(`IndexCleanup`, `IndexCleanupQueryRepository`)도 고쳤다.
- clear 옵션은 조정하지 않았다. PA와 PL이 코드로 확인한 결과는 다음과 같다.
  - `complete`: 삭제는 `changeState`의 flush·clear 뒤에 있다. 그 사이에는 native upsert뿐이고, 삭제 뒤에는 return만 있다.
  - `prepareCleanup`: Board를 읽기만 하고, 삭제한 뒤 return한다.
  - `finishCleanup`: 삭제만 한다.
  - 어느 지점에서든 대기 중인 변경은 flushAutomatically로 먼저 반영된다. 그래서 clear로 잃는 변경이 없다.
- 회귀 테스트 `IndexCleanupConcurrentDeleteTest`를 추가했다(실제 PostgreSQL, 2건).
  - 한 트랜잭션에서 `findById`로 기록을 영속성 컨텍스트에 올린다. 그다음 같은 행을 JDBC로 지우고 `deleteByPostId`를 부른다. 예외 없이 0건이 나와야 한다.
  - red 재현: 골격(`deleteById` 위임)에서 `ObjectOptimisticLockingFailureException`(`StaleObjectStateException`)이 났다.
  - PL 확인: `jdbc`는 같은 DataSource라 JpaTransactionManager 트랜잭션의 같은 커넥션에 참여한다. PA는 "다른 커넥션"이라고 보고했지만, 이 테스트는 두 트랜잭션의 실제 경합이 아니다. "select 뒤 행이 사라진" 상태를 결정적으로 재현한 것이다. Hibernate의 0행 delete 판정은 같은 경로라서 회귀 확인용으로는 충분하다고 판단했다. 두 트랜잭션 경합은 래치가 필요하고 불안정해 추가하지 않았다.
- 구현 자동 수정, 테스트 보완, 보고 복구, 재호출은 모두 0회다.

## 2. 병합 전 확인

- 보호 경로: `develop-indexing...develop-indexing-PA8`에서 바뀐 파일은 5개다. 모두 `policy-chat-backend/src/{main,test}/java/com/easypolicy/indexing/` 아래에 있다.
- 테스트 커밋 순서: `test:`(`3831987`)이 `fix:`(`a2208dd`)보다 앞이다. `git diff 3831987 a2208dd -- policy-chat-backend/src/test`는 비어 있다.
- 병합 `52aee29`는 충돌 없이 끝났다. `git diff develop-indexing-PA8 52aee29`가 비어 있다.
- 정리: PA8 worktree, `develop-indexing-PA8`, `worktree-agent-*` 브랜치를 지웠다. 원격에는 올리지 않았다.

## 3. 검증

| 대상 | 실행 주체·커밋 | 명령 | 종료 코드 | 결과 |
|---|---|---|---|---|
| 백엔드 전체 build | PA8, `a2208dd` | `./policy-chat-backend/gradlew -p policy-chat-backend build` | 0 | 253건 중 실패 0, 오류 0, 건너뜀 4(기존 `OllamaEmbeddingLiveTest`) |
| 통합 build | `52aee29` | 위 결과를 재사용 | - | 트리가 `a2208dd`과 같다(작업 흐름 9절) |
| Compose 재기동 | PL, `52aee29`, 19:24 | `docker compose up -d --build --wait` | 0 | backend 새 이미지(10:24:37Z 빌드), `/actuator/health` 200(db·ES UP) |

### 로컬 HTTP·DB 확인 (실제 Ollama)

| 흐름 | 결과 |
|---|---|
| 게시판 1의 과거 글 2 발행 `POST /api/posts/2/publish` | `202 QUEUED`(job 8). 약 3초 뒤 `SUCCESS`, `processed 2/2`(`GET /api/jobs/8`). `activePostId` 1 → 2. `index_cleanups`에 글 1이 10:30:18Z 예정으로 생겼다. 글 2에는 정리 기록이 없어서 complete의 삭제가 0건으로 끝났지만 예외는 나지 않았다 |
| 정리 기록 삭제(글 1) | 19:30:42에 `index_cleanups`가 0건이다. ES `regulations-v1`에는 `2:5`, `2:6`, `3:8`, `3:9`만 남았고, 글 1 문서(`1:2`, `1:3`)는 지워졌다 |
| backend 로그(10:24:30Z 이후) | ERROR 0건 |

## 4. 리뷰에서 볼 부분

필수 리뷰 대상(색인 Job 상태 전이와 발행 전환 트랜잭션)을 바꿨다.

- `complete` 안에서 `clearAutomatically`가 일어나는 위치. 삭제 뒤에 영속성 컨텍스트를 쓰는 코드가 없어야 한다.
- 회귀 테스트가 두 트랜잭션 경합이 아니라 같은 트랜잭션 안의 재현이라는 한계(1절)를 받아들일지.

## 5. 시간

| 구간 | 시각(KST) |
|---|---|
| PL 시작, 지시서 작성 | 19:20 ~ 19:21 |
| PA8 실행 | 19:21:00 ~ 19:24:08 |
| 검토, 병합, Compose 재빌드, 발행 확인 | 19:24 ~ 19:26 |
| 정리 기록 삭제 대기, 보고 | 19:26 ~ 19:31 |
