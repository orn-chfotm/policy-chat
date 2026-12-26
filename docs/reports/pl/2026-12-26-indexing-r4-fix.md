# 색인 4차 리뷰 R4-1 수정 보고

- 근거: [4차 리뷰](../review/2026-12-26-indexing-r4.md) R4-1, 개정 규칙 `policy-chat-backend/.claude/rules/persistence/01-repository.md`(D-30, `dd224b4`), 사용자 승인 변경 1~3. [기획](../pm/2026-12-24-indexing.md)은 같은 승인 범위라 재사용했다.
- 통합 브랜치: `develop-indexing`. 시작 `dd224b4`, 병합 `206d443`. push, `develop`·`main` 병합, `develop` 하네스 병합(`0df4838`)은 하지 않았다.

## 1. 작업 분리와 결과

| 단위 | 브랜치·커밋 | test-first | hook 판정 |
|---|---|---|---|
| PA7: PK 단건 직접 쿼리를 JPA 기본 기능으로 교체 | `develop-indexing-PA7`, `2b67fe1`(`refactor:`) | integrated. 새 테스트 없음, 테스트 diff 없음 | PA ✅ 성공(19:06:55) |

- `failExhausted`: QueryRepository에서 제거했다. claim에서 `findById` → `IndexingJob.failExhausted(error)`(QUEUED·RUNNING·VERIFYING에서만, 아니면 새 코드 `INDEXING_JOB_NOT_IN_PROGRESS` 409) → `indexingJobRepository.flush()` 순으로 처리한다. 행이 없으면 `INDEXING_JOB_NOT_FOUND`로 claim을 롤백한다. claim이 잠근 행이라 일어날 수 없는 불변식 위반이다.
- 정리 기록 delete: QueryRepository에서 제거하고 새 `IndexCleanupRepository extends JpaRepository<IndexCleanup, Long>`의 `deleteById`로 바꿨다(complete·prepareCleanup·finishCleanup). `IndexCleanupQueryRepositoryImpl`의 `JPAQueryFactory`를 지웠다. `IndexCleanup`과 interface의 Javadoc을 실제 쓰임에 맞게 고쳤다.
- 규칙 핵심 6: 사유가 없던 `updateProcessed`·`changeState`·`fail`·`lockOwned`에 사유 Javadoc(동시성 제어용 조건부 update·잠금, owned 조건 재사용)을 보탰다. native 5개는 이미 사유가 있었다.
- 새 테스트 없음. 사유: 동작 변경이 없다. 소진 경로는 `IndexingWorkerRecoveryTest.failsJobAfterFourRuns`가 실제 PostgreSQL로 덮는다. 엔티티의 상태 위반 분기는 `lockNextClaimable`이 세 상태만 골라 claim에서 도달할 수 없다.

### PL이 확인한 고려점

| 항목 | 결과 |
|---|---|
| claim 전제 | 같은 `@Transactional` claim에서 native `FOR UPDATE SKIP LOCKED`로 잠근 뒤 `findById`로 읽는다. 다른 트랜잭션과 경쟁하지 않는다 |
| flush 시점 | 자기 트랜잭션이 잠근 행은 SKIP LOCKED가 건너뛰지 않는다. 그래서 변경이 다음 `lockNextClaimable` 전에 반영되지 않으면 같은 Job을 다시 고르는 무한 루프가 된다. Hibernate 7.4.15의 native 쿼리 전 자동 flush에 기대지 않고 명시적 `flush()`를 두었다 |
| 영속성 컨텍스트 | claim에서 컨텍스트에 올라오는 것은 소진 Job뿐이고 flush로 DB와 같다. 이어지는 native `start`는 다른 행이다 |
| updatedAt | `@EnableJpaAuditing` + `@LastModifiedDate`로 갱신된다. 로컬에서 확인했다(3절) |
| deleteById, 행 없음 | Spring Data JPA 4.2.0 `SimpleJpaRepository.deleteById`를 PL이 역어셈블해 `findById(id).ifPresent(this::delete)`임을 확인했다. 행이 없으면 예외가 나지 않는다 |
| 같은 postId를 schedule 직후 삭제 | 없다. complete의 `schedule`은 `previousPostId`(≠ `job.postId`)에만 쓴다. 삭제는 `changeState`의 clear 뒤에 일어난다 |

### 사용자 결정이 필요한 점: 동시 삭제 (F)

- 예전 QueryDSL delete는 행이 없으면 0건으로 끝났다. `deleteById`는 select한 뒤 flush 때 delete를 보낸다. 그 사이에 다른 트랜잭션이 같은 행을 지우고 커밋하면, Hibernate가 0행 delete를 `StaleStateException`(Spring은 `ObjectOptimisticLockingFailureException`)으로 던질 수 있다. PA의 판단이고 소스나 테스트로 확인하지는 않았다.
- 현실적인 경로는 서버가 여러 대일 때 두 정리 Worker가 같은 `findDue` 항목을 동시에 처리하는 경우다. 이때 `IndexingWorker`의 정리 루프가 대상마다 `RuntimeException`을 잡아 `postponeCleanup`(upsert)으로 미룬다. 그래서 다음 주기에 다시 확인하며, 활성 글이면 기록만 지운다. 데이터는 손상되지 않고 기록이 한 번 다시 생기는 정도다.
- complete와 정리 Worker가 같은 글을 동시에 지우는 경우도 있다. 이때 complete가 지면 발행 전환 트랜잭션이 롤백된다. 이 경우는 ES 삭제가 진행되는 동안 retry, 색인, 발행이 모두 끝나야 해서 창이 매우 좁다.
- 선택지는 셋이다.
  - (a) 그대로 둔다.
  - (b) 멱등 삭제를 직접 쿼리로 되돌린다. 규칙상 "동시성 제어" 사유를 적어야 한다.
  - (c) complete 쪽 삭제만 예외에 견디게 한다.
- 이번 범위에서는 바꾸지 않았다.

## 2. 병합 전 확인

- 보호 경로: `develop-indexing...develop-indexing-PA7` 변경 파일 9개가 모두 `policy-chat-backend/src/main/java/com/easypolicy/indexing/` 아래다. 테스트·마이그레이션·공유 파일은 바꾸지 않았다.
- 병합 `206d443`은 충돌 없이 끝났다. `git diff develop-indexing-PA7 206d443`이 비어 있다.
- 정리: PA7 worktree, `develop-indexing-PA7`, `worktree-agent-*` 브랜치를 지웠다(원격에 올리지 않았다).

## 3. 검증

| 대상 | 실행 주체·커밋 | 명령 | 종료 코드 | 결과 |
|---|---|---|---|---|
| 백엔드 전체 build | PA7, `2b67fe1` | `./policy-chat-backend/gradlew -p policy-chat-backend build` | 0 | 250건 중 실패 0, 오류 0, 건너뜀 4(`OllamaEmbeddingLiveTest`, 이전과 같다) |
| 통합 build | `206d443` | 위 결과를 재사용 | - | 트리가 `2b67fe1`과 같다(작업 흐름 9절) |
| Compose 재기동 | PL, `206d443`, 19:07 | `docker compose up -d --build --wait` | 0 | backend 새 이미지로 기동, `/actuator/health` 200(db·ES UP) |

### 로컬 HTTP 확인 (실제 Ollama)

| 흐름 | 결과 |
|---|---|
| 게시판 1의 과거 글(1) 발행 `POST /api/posts/1/publish` | `202 QUEUED`(job 7) → 8초 안에 `SUCCESS`, `processed 2/2`. `activePostId` 2 → 1, `index_cleanups`에 글2가 5분 뒤로 예정 |
| 시도 소진 실패 (claim의 `findById` + 엔티티 메서드 경로) | 로컬 DB에서 job 4(FAILED)를 `QUEUED, attempt=4`로 직접 바꿔 재현했다. 0.8초 안에 `FAILED`가 되었다. error는 소진 문구, fence 3 그대로(start 안 함), `updated_at`은 감사로 새 시각(10:08:10Z)이다. 함께 예정된 글4 정리 기록은 바로 처리돼 남지 않았다(`deleteById`). 로컬 job 4의 error 문구는 이전 입력 한도 문구에서 소진 문구로 바뀌었다 |
| 정리 기록 삭제 (글2, 19:13:02 예정) | 19:13:08에 `index_cleanups` 0건이다. ES `regulations-v1`에는 `1:2`, `1:3`(게시판 1의 글1)과 `3:8`, `3:9`(게시판 2)만 남아, 글2 문서(`2:5`, `2:6`)가 지워졌다 |
| backend 로그 (19:07 이후) | ERROR 0건이다 |

## 4. 리뷰에서 볼 부분

필수 리뷰 대상(색인 Job 상태 전이)을 바꿨다.

- claim의 `findById` → `failExhausted` → `flush` 순서가 잠금·SKIP LOCKED와 함께 무한 루프 없이 동작하는지, 그리고 예외(`INDEXING_JOB_NOT_FOUND`·`NOT_IN_PROGRESS`)로 claim이 롤백될 때 Worker 루프가 어떻게 동작하는지.
- `deleteById`의 동시 삭제 때 예외(1절 F)를 받아들일지.

## 5. 시간·횟수

| 구간 | 시각(KST) |
|---|---|
| PL 시작, 지시서 작성 | 19:02 ~ 19:03 |
| PA7 실행 | 19:03:57 ~ 19:06:55 |
| 검토, 병합, Compose 재빌드, HTTP 확인 | 19:07 ~ 19:09 |
| 정리 기록 삭제 대기, 보고 | 19:09 ~ 19:14 |

구현 자동 수정, 테스트 보완, 보고 복구, 재호출은 모두 0회다.
