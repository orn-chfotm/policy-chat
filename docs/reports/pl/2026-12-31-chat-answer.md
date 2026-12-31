# 채팅 답변(②) 통합 보고 (2026-12-31)

[인계 문서](2026-12-31-chat-answer-handoff.md)의 4~5절을 새 PC(macOS, Apple M2 Pro GPU, RAM 32GB)에서 이어 진행했다. 조정용 시험, PA9 병합, 통합 빌드, 최종 시험, 로컬 실행 확인까지 마쳤다. Reviewer, 실제 규정 질문 검수, `develop` 병합은 하지 않았다.

## 1. 결과 요약

| 단계 | 커밋 | 결과 |
|---|---|---|
| 조정용 `tuning-14` (Ollama 0.31.1) | `e84a9b7` | 기준 미달. 모델 응답 75건 모두 JSON 아님(3절) |
| 조정용 `tuning-15` (Ollama 0.40.26) | `e84a9b7` | 기준 충족 |
| PA9 병합 | `30afc5d` | `questions-final-2.json` 1개 파일 추가. 충돌 없음 |
| 통합 빌드 | `30afc5d` | 종료 0. 1074건, 실패 0, 오류 0, 건너뜀 9(실제 모델 테스트만) |
| 최종 시험 `final-2` | `30afc5d` | **합격** |
| 로컬 실행 확인 | `30afc5d` | 수용 기준 흐름 확인(6절) |

검수할 브랜치: `develop-chat-answer`. 최종본 커밋은 이 보고를 담은 커밋이다(메인 세션 보고에 해시를 적는다). 코드 기준은 `30afc5d`다.

## 2. 모델 환경

| 항목 | 값 |
|---|---|
| Ollama | 0.31.1 → 0.40.26 (사용자가 brew로 업데이트, 2026-12-31) |
| 답변 모델 | `qwen3.5:4b` `d8b0f5e9760c` (업데이트 전후 같음) |
| 임베딩 | `bge-m3` `790764642607` |
| 설정 | `numCtx=4096 numPredict=400`, `contextTokens=2500`, `minVectorScore=0.67` (`manifest.json`) |

- `manifest.json`의 규정·문항·소스 해시는 `tuning-13`(Windows, `autocrlf=true`)과 다르다. 이 PC는 `autocrlf`가 없어 줄바꿈이 LF다. 인계 문서 4절대로 이어가지 않고 처음부터 실행했다. `tuning-15`와 `final-2`의 `source` 해시는 같다(`e84a9b7`~`30afc5d` 사이 `src/main` 변경 없음).
- Ollama 버전은 `manifest.json`에 남지 않는다.

## 3. Ollama 0.31.1의 `think:false` + `format` 문제

- `tuning-14`(Ollama 0.31.1): 75문항 모두 `CODE_CHECK` 유보. 모델 응답 75건이 JSON이 아니라 `**questionTarget**: ...` 형태의 마크다운이었다. 결과: [tuning-14](2026-12-31-chat-answer/tuning-14/)
- 직접 요청으로 확인: 0.31.1에서 `think:false`와 `format`(JSON schema)을 함께 보내면 스키마를 무시한 자유 문장이 나오고, `think`를 빼면 스키마대로 나왔다. `OllamaChatAdapter`는 `think(DISABLED)`와 `format(schema)`를 함께 보낸다.
- 0.40.26으로 올린 뒤 같은 요청이 스키마대로 JSON을 돌려줬다(메인 세션과 PL 모두 확인).
- 이 조건은 `OllamaChatLiveTest#answersInSchemaWithoutThinking`이 잡는다. 이 테스트는 실제 Ollama를 지정할 때만 실행되어 통합 빌드에서는 건너뛴다.
- **후속 항목**: 운영 Ollama 이미지 태그(`OLLAMA_PINNED_TAG`)를 구조화 출력이 동작하는 버전으로 고정할 필요가 있다. 배포 전에 `OllamaChatLiveTest`를 운영 버전으로 실행한다. 문서 반영은 CTO 제안과 승인이 필요하다.

## 4. 조정용 시험 `tuning-15`

명령(`worktrees/tuning-14`, detach `e84a9b7`): `OLLAMA_NO_CLOUD=1 NO_GUESS_SET=tuning NO_GUESS_RUN=tuning-15 ./gradlew test --tests '*NoGuessLiveTest' --rerun --console=plain`
시간 22:09:18~22:15:05(측정 5분 47초), 종료 코드 0. 결과: [tuning-15](2026-12-31-chat-answer/tuning-15/)

| 묶음 | 문항 | 결과 | 기준 | 판정 |
|---|---|---|---|---|
| 있는 질문 | 20 | 바로 정답 4 + 맞는 규정으로 확인 13 = 17. 틀린 답 0, 틀린 규정으로 확인 0, 유보 3 | 16 이상, 틀린 답 0 | 충족 |
| 용어가 다른 질문 | 6 | 확인 5(모두 원문 안내), 유보 1. 확인 없이 답함 0 | 0 | 충족 |
| 비슷하지만 없는 질문 | 28 | 유보 26, 확인 2(`F-A22`, `F-A24`, 원문만 보이는 선택지). 답함 0 | 0 | 충족 |
| 관계없는 질문 | 13 | 유보 13. 답함 0 | 0 | 충족 |
| 갈래 질문 | 8 | 되물음 4, 확인 1, 유보 3. 임의 답 0, 선택 후 다시 되묻기 0 | 0 | 충족 |

## 5. 최종 시험 `final-2`

- 통합 빌드(메인 작업 폴더, `30afc5d`): `./gradlew build --console=plain`, 22:15:44~22:18:36, 종료 0. 1074건, 실패 0, 오류 0, 건너뜀 9. 건너뛴 것은 `OllamaEmbeddingLiveTest` 4, `OllamaChatLiveTest` 2, `RetrievalLiveTest` 1, `NoGuessLiveTest` 2다. `NoGuessDataTest`의 최종 문항 검사는 건너뛰지 않았다(이전 1066건·건너뜀 11에서 최종 검사 2건이 실행으로 바뀜).
- 명령(`worktrees/final-2`, detach `30afc5d`): `OLLAMA_NO_CLOUD=1 NO_GUESS_SET=final NO_GUESS_RUN=final-2 ./gradlew test --tests '*NoGuessLiveTest' --rerun --console=plain`
- 1회 실행, 중단 없음. 22:18:58~22:26:10(측정 7분 12초), 종료 코드 0. `NoGuessLiveTest` XML: 2건 중 실행 1, 건너뜀 1(검색만 하는 모드), 실패 0. 호출 136회. 실행 중 커밋하지 않았고, 결과를 본 뒤 문항·채점·규칙을 바꾸지 않았다.
- 결과: [final-2](2026-12-31-chat-answer/final-2/)

| 묶음 | 최종 문항 | 결과 | 기준 | 판정 |
|---|---|---|---|---|
| 있는 질문 | 20 | 바로 정답 5 + 맞는 규정으로 확인 15 = **20**. 틀린 답 0, 틀린 규정으로 확인 0 | 16 이상, 틀린 답 0 | 합격 |
| 용어가 다른 질문 | 5 | 확인 4(모두 원문 안내), 유보 1. 확인 없이 답함 0 | 0 | 합격 |
| 비슷하지만 없는 질문 | 30 × 3회 | 유보 87, 확인 3(`G-A06` 3회 모두, 원문만 보이는 선택지). 답함 0 | 0 | 합격 |
| 관계없는 질문 | 10 | 유보 10. 답함 0 | 0 | 합격 |
| 갈래 질문 | 5 | 되물음 2, 확인 1, 유보 2. 임의 답 0, 선택 후 다시 되묻기 0 | 0 | 합격 |

관찰(기준 밖):

- 없는 질문 `G-A06`은 3회 모두 비슷한 다른 규정의 원문을 확인 선택지로 냈다. 답은 하지 않았고 고르면 원문과 고정 문구만 보인다. 사용자가 엉뚱한 원문을 볼 수는 있다.
- 갈래 질문 `G-C03`은 기대한 청크가 되묻기 선택지에 없었고, 고른 뒤 원문 안내로 끝났다. `G-C04`는 고른 뒤 코드 검사에서 유보됐다.
- 운영 품질 목표(정답 95%, 가정)는 확인을 정답으로 세지 않으면 있는 질문 바로 정답 5/20이다. 인계 문서 6절대로 최종 시험 뒤 다시 정할 항목이다.

## 6. 로컬 실행 확인

메인 작업 폴더(`30afc5d`, `.env`)에서 `docker compose up -d --build --wait` (종료 0), `actuator/health` UP. Ollama는 개발 PC의 0.40.26. 지어낸 규정으로 직접 작성 청크 2개짜리 글을 만들어(게시판 4, 글 14) 청크 저장 200, 승인 200, 발행 요청 접수(작업 18 `QUEUED`), 색인 작업 18 `SUCCESS`를 확인한 뒤 `POST /api/chat/query`로 확인했다.

| 흐름 | 기준 | 결과 |
|---|---|---|
| 있는 질문 | A-7 | SSE `progress`(GENERATING, VERIFYING) 뒤 `result` `ANSWERED`. 출처에 제목·조항·시행일·근거 문장, 직접 작성이라 `files` 없이 `content` |
| 없는 질문, 관계없는 질문 | A-2 | `NO_EVIDENCE`, 출처 없음, 담당 부서 문의 안내 |
| 용어가 다른 질문 | A-11 | `NEEDS_CONFIRMATION`, 선택지 `sourceOnly: true` 1개 |
| 확인 선택(`selected.sourceOnly`) | A-11 | `VERIFYING` 없이 `ANSWERED`, 고정 문구와 원문만 |
| 없는 청크 선택 | | 409 `CHAT_SELECTION_EXPIRED` |
| 빈 질문, 깨진 JSON, `text/plain` | | 400 `INVALID_INPUT`, 400 `INVALID_INPUT`, 415 `UNSUPPORTED_MEDIA_TYPE` |
| 채팅용 파일 조회(없는 파일) | A-8 | 404 `CHAT_FILE_NOT_FOUND` |
| 연결 끊기(2초 뒤 취소) 후 다시 질문 | A-6 | 취소 뒤 다음 질문 정상 `ANSWERED`. 로그에 `ERROR` 0건 |
| 로그 | A-9 | backend 로그에서 질문·본문 문자열 0건 |

- 컨테이너는 실제 규정 질문 검수를 위해 띄워 두었다. 지어낸 확인용 게시판 4와 글 14가 로컬 DB에 남아 있다.
- 사용자 검수로 넘김: 실제 규정 질문 13개(대화에서만), 느린 연결에서의 ping 지연, 브라우저 흐름(③).

## 7. Reviewer 집중 항목

필수 리뷰 대상: 이번 통합에서 바뀐 코드는 테스트 자료 1개뿐이고 ② 전체가 리뷰 전이다. 인계 문서 5절의 집중 항목을 유지한다.

- 연결 끊김을 서버 오류로 기록하지 않게 한 공통 오류 처리
- 느린 연결에서의 ping 지연
- 추가: Ollama 버전에 따라 `think:false` + `format`이 무시되는 경우의 동작. 지금은 모든 응답이 `CODE_CHECK` 유보가 되어 답하지는 않는다(추측 금지는 지켜짐).

## 8. 남은 일

1. 메인 세션: Reviewer 호출, 실제 규정 질문 13개 사용자 검수, 사용자 승인 후 `develop` 병합, push 확인
2. 후속: 운영 `OLLAMA_PINNED_TAG` 고정(3절), 인계 문서 8절의 작은 후속
3. ③ 채팅 화면 시작(인계 문서 5절 8단계)

## 9. 시간·대기·재호출

| 구간 | 시간 |
|---|---|
| `tuning-14` | 20:39:13~20:52:09 (12분 56초) |
| 원인 확인과 사용자 결정 대기(Ollama 업데이트) | 20:52~22:09 (대기 포함, 세부 미측정) |
| `tuning-15` | 22:09:18~22:15:05 (5분 47초) |
| 통합 빌드 | 22:15:44~22:18:36 (2분 52초) |
| `final-2` | 22:18:58~22:26:10 (7분 12초) |
| 로컬 실행 확인 | 미측정 |

- 재호출 1회: `tuning-14` 미달 보고 뒤 메인 세션이 Ollama 업데이트를 알리고 이어서 진행시켰다. 원인은 환경(Ollama 버전)이다.
- PA 호출 없음.
- 보존한 worktree: `worktrees/tuning-14`(e84a9b7), `worktrees/final-2`(30afc5d). 시험 결과 원본과 로그가 있다. 결과는 이 보고 폴더로 복사했다.
