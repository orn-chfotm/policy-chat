# indexing 작업 인계 (2026-12-26)

다른 PC에서 ES 색인 작업을 이어가기 위한 기록이다. 앞선 내용은 [중간 보고](2026-12-24-indexing.md), 수용 기준은 [PM 기획](../pm/2026-12-24-indexing.md)에 있다.

## 브랜치

| 브랜치 | 내용 |
|---|---|
| `develop` | 관리자 기능, 공통 하네스까지 병합됨 |
| `develop-indexing` | 통합 브랜치. 임베딩, 발행·Job API, 관리자 발행 화면, ES 색인 어댑터 병합됨. `develop`의 최신 하네스 병합(`0df4838`)은 아직 들어 있지 않다 |
| `develop-indexing-PA5` | T6(색인 Worker, 검증, 발행 전환, 정리, 복구). 구현 커밋 `b190dc3`. 테스트 1건 실패로 병합 보류. 이 인계 문서는 없다 |

## 멈춘 지점

- PA5 전체 빌드: 250건 중 실패 1, 건너뜀 4(실제 Ollama 테스트).
- 실패: `IndexingWorkerPublishTest.buildsEmbeddingInputAndDocumentFields` 87행. ES에서 읽은 문서에 `embedding`이 없다.
- 추정 원인: ES 9.2부터 `_source` 응답에서 벡터를 기본으로 뺀다. 실제로 옵션을 넣어 확인하지는 않았다.
- 제안: `IndexingWorkerTestSupport.documents()`의 조회에 `excludeVectors(false)`를 추가한다. 단언, 구현, 인덱스 설정은 바꾸지 않는다.
- **사용자 결정 대기**: T6은 작업 단위당 1회인 테스트 보완을 이미 썼으므로(`a83bf73`) 이 수정에는 사용자 승인이 필요하다.
- 88~94행의 단언은 아직 실행된 적이 없어 새 실패가 나올 수 있다.

## 남은 순서

1. 위 승인을 받아 테스트를 보완하고 전체 빌드를 통과시킨 뒤 PA5를 `develop-indexing`에 병합한다.
2. 통합 빌드·테스트, 로컬 Ollama·ES·DB로 발행 흐름 확인, 수용 기준 24개 대조, 중간 보고 문서 갱신.
3. 최종본 커밋으로 Reviewer 호출. 색인 작업은 아직 리뷰를 받지 않았다.
4. 사용자 화면 검수와 확인 후 `develop`에 병합한다.

## 리뷰 때 볼 부분

- 저장소 규칙은 claim에만 native query를 허용한다고 PA가 보고했다. T6은 lease 갱신, 상태 변경, `index_cleanups`에도 썼다.
- 발행 전환의 잠금 순서와 소유권(owner·fence) 확인. 글 복제와 전환이 겹치는 테스트는 없다.
- 서버 종료 때 색인 스레드가 중단 신호를 받는지는 확인하지 못했다.

## 확인·후속

- 관리자 화면을 `http://<서버 IP>`로 열면 `crypto.randomUUID()`를 쓸 수 없어 발행이 안 된다. IP 접속이 필요한지 사용자 답을 기다린다.
- 발행 확인창 문구가 의도에 맞는지 확인이 필요하다.
- `docs/project/database/postgresql/01-data-model.md` 첫 문단의 "`indexing_jobs`, `index_cleanups`는 아직 만들지 않았다"는 구현 뒤 CTO가 고친다.
- 보호 경로 hook이 `rm {폴더/파일,b}` 같은 중괄호 형태를 막지 못한다. 다음 하네스 수정 때 보강한다.

## 새 PC 준비

- git에 없는 것: `.env`(`.env.example`을 복사해 `DB_PASSWORD`를 채운다), DB·ES 데이터, Ollama 모델(`bge-m3`, `qwen3.5:4b`), `docs/reference/document/`의 기획서 PDF와 복리후생 PDF, 하네스 단계 기록 `docs/reports/steps/`.
- 복리후생 PDF는 커밋하지 않는다. 기존 PC에서는 `.git/info/exclude`로 막았는데 이 설정은 옮겨지지 않는다. 파일을 복사하면 새 PC에도 `/docs/reference/document/이지미디어*.pdf`를 추가한다.
- Windows에서는 `git config core.longpaths true`를 설정한다.
- 실행 방법은 [Docker 배포](../../project/infra/docker/01-deployment.md) 3절을 따른다.
- 백엔드 테스트는 Docker가 필요하다. 처음 실행하면 ES 테스트 이미지를 새로 만든다.
