# 색인 리뷰 필수 지적 R-1 수정 보고

- 근거: [리뷰](../review/2026-12-26-indexing.md) R-1(필수), S-3(권장), 사용자 결정 1안(2026-12-26), 개정 규칙 `policy-chat-backend/.claude/rules/persistence/01-repository.md`(D-30, `b293097`), [기획](../pm/2026-12-24-indexing.md) 재사용(같은 승인 범위)
- 통합 브랜치: `develop-indexing`. 시작 `b293097`, 병합 `97a4627`. push, `develop`·`main` 병합, `develop` 하네스 병합(`0df4838`)은 하지 않았다. S-1, S-2는 범위 밖이라 하지 않았다.

## 1. 작업 분리와 결과

| 단위 | 브랜치·커밋 | test-first | hook 판정 |
|---|---|---|---|
| PA6: 색인 저장소 쿼리 전환 | `develop-indexing-PA6`, `ee30158`(`refactor:`) | integrated. 동작 변경 없는 리팩터링이라 기존 테스트를 회귀 테스트로 썼다 | PA ✅ 성공(17:05:38) |

- QueryDSL로 바꾼 것: `lockOwned`(id만 select + `PESSIMISTIC_WRITE`), `updateProcessed`·`changeState`·`fail`·`failExhausted`(QueryDSL update, owner·fence·`state in (RUNNING, VERIFYING)` enum 조건), `IndexCleanupQueryRepositoryImpl.delete`(QueryDSL delete). 벌크 앞 `flush`, 뒤 `clear`, `updatedAt`은 마이크로초로 자른 `Instant.now()`를 직접 set.
- delete를 위해 `index_cleanups` Entity `IndexCleanup`(`indexing/domain`)을 추가했다. 저장에는 쓰지 않는다. 마이그레이션은 바꾸지 않았고 `ddl-auto: validate`를 통과했다.
- native 유지와 메서드별 Javadoc 이유: `lockNextClaimable`(SKIP LOCKED, 만료 비교 DB 시계), `start`·`extendLease`(lease DB 시계 계산), `findDue`(만기 DB 시계 비교), `schedule`(ON CONFLICT upsert, DB 시계). 클래스 Javadoc의 일괄 설명은 지웠다.
- S-3: QueryDSL과 native가 섞여 규칙 2절의 `*QueryRepository`/`Impl` 구성에 맞으므로 이름은 유지하고 interface Javadoc을 실제와 맞게 고쳤다.
- 새 테스트 없음. 사유: 동작 변경이 없고, owner·fence 상실은 `IndexingWorkerRecoveryTest`·`IndexingWorkerFailureTest`, 전환의 잠금·소유 재확인은 `IndexingWorkerPublishTest`(`transitionChecksOwnershipAfterLockingBoard` 등)·`IndexingConsistencyTest`, 정리 기록 delete는 `IndexingWorkerCleanupTest`가 덮는다. 테스트 diff는 없다(`b293097..ee30158`).

### PL이 확인한 고려점

| 항목 | 결과 |
|---|---|
| `updated_at` 출처가 DB 시계 → 앱 시계로 바뀜 | main 코드에서 `indexing_jobs.updated_at`을 읽는 곳이 없다. lease·만료·claim은 `lease_until`과 DB `now()`만 쓰고, 이 쿼리들은 native로 남았다. 판정 영향 없음 |
| flush/clear와 트랜잭션 흐름 | `complete()`는 board 잠금 → `lockOwned` → `postService.publish` → `changeState(SUCCESS)` 순이다. `changeState`의 flush가 publish의 Entity 변경을 먼저 저장하고, clear 뒤에는 native `schedule`만 이어져 detach 영향이 없다. `claim()`의 `failExhausted` 뒤도 `schedule`뿐이다 |
| 잠금 방식 | `for update` → Hibernate PostgreSQL `PESSIMISTIC_WRITE`(`for no key update`). `indexing_jobs`를 참조하는 FK가 없어 `FOR KEY SHARE` 차이의 영향이 없다. id만 select해 1차 캐시에 Job Entity가 올라가지 않는다. 잠금 순서 board → job → post → cleanup와 owner·fence 의미는 그대로다 |

## 2. 병합 전 확인

- 보호 경로: `develop-indexing...develop-indexing-PA6` 변경 파일 5개(모두 `policy-chat-backend/src/main/java/com/easypolicy/indexing/`)에 보호 경로 없음.
- 병합 `97a4627`은 충돌 없음. `git diff develop-indexing-PA6 97a4627`이 비어 있어 트리가 `ee30158`과 같다.
- 정리: PA6 worktree, 로컬 `develop-indexing-PA6`, `worktree-agent-*` 브랜치를 지웠다(원격에는 올리지 않았다).

## 3. 검증

| 대상 | 실행 주체·커밋 | 명령 | 종료 코드 | 결과 |
|---|---|---|---|---|
| 백엔드 전체 build | PA, `ee30158`, 17:05 | `./policy-chat-backend/gradlew -p policy-chat-backend build` | 0 | 250건 중 실패 0, 오류 0, 건너뜀 4(`OllamaEmbeddingLiveTest`). PL이 결과 XML 21개를 다시 셌다 |
| 통합 build | `97a4627` | 위 결과 재사용 | - | 트리가 `ee30158`과 같고 같은 PC·도구(작업 흐름 9절) |
| Compose 재기동 | PL, `97a4627`, 17:06 | `docker compose up -d --build --wait` | 0 | backend 새 이미지로 17:06:16 기동, `/actuator/health` 200(db·ES UP) |

### 로컬 HTTP 재확인 (실제 Ollama `bge-m3`)

| 흐름 | 결과 |
|---|---|
| 게시판 1의 과거 글(2) 발행 `POST /api/posts/2/publish` | `202 QUEUED` → `SUCCESS`(약 3초), `processed 2/2`, fence 1. `activePostId` 1 → 2, `index_cleanups`에 글1이 5분 뒤로 예정 |
| 실패 Job 재시도 `POST /api/jobs/4/retry` | `202 QUEUED` → 같은 원인(입력 한도 초과)으로 `FAILED`, fence 3. 오류 문구는 이전과 같다 |
| 정리 기록 삭제(QueryDSL delete 경로, 17:11:37 예정) | 17:12:18에 `index_cleanups` 0건. ES `regulations-v1`에 `2:5`, `2:6`(게시판 1의 글2), `3:8`, `3:9`(게시판 2)만 남아 글1 문서가 지워졌다 |
| backend 로그(17:06 이후) | ERROR 0건 |

## 4. 리뷰에서 볼 부분

필수 리뷰 대상(색인 Job, 발행 전환)을 바꿨다.

- `lockOwned`의 QueryDSL 잠금(scalar select + `PESSIMISTIC_WRITE`)이 전환 중 소유권 재확인을 기존과 같게 보장하는지. 생성 SQL은 직접 보지 않았고 기존 테스트 통과로 판단했다.
- `changeState`·`fail` 안의 flush/clear가 `complete()`·`claim()`·실패 기록 흐름의 Entity 변경을 잃지 않는지.
- `IndexCleanup` Entity 매핑이 V2와 맞는지, 저장에 쓰이지 않는지.

## 5. 시간·횟수

| 구간 | 시각(KST) |
|---|---|
| PL 시작, PA6 브랜치 생성 | 17:02 |
| PA6 실행 | 17:02:26 ~ 17:05:38 |
| 검토, 병합, Compose 재빌드, HTTP 확인 | 17:05 ~ 17:07 |
| 정리 기록 삭제 대기와 보고 | 17:07 ~ 17:12 |

구현 자동 수정 0회(PA가 첫 build에서 통과), 테스트 보완 0회, 보고 복구 0회, 재호출 0회. PL 자신은 PA 대기 중 step-result 블록 누락으로 hook 보완 요구를 1회 받았다(PA 완료 전에 응답을 끝낸 탓).
