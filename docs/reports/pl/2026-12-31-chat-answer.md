# 채팅 답변(②) 통합 보고 — 새 PC 조정용 시험 (2026-12-31)

[인계 문서](2026-12-31-chat-answer-handoff.md) 4절에 따라 macOS·GPU PC에서 `tuning-13`을 잇지 않고 `tuning-14`를 처음부터 실행했다. **기준 미달이라 5절 2단계(PA9 병합) 이후는 진행하지 않았다.**

## 1. 실행

| 항목 | 값 |
|---|---|
| 장비 | macOS, Apple M2 Pro(GPU), RAM 32GB |
| 코드 | `e84a9b7`, detach worktree `worktrees/tuning-14` (작업 트리 깨끗함) |
| 모델 | Ollama 0.31.1, `qwen3.5:4b` `d8b0f5e9760c`, `bge-m3` `790764642607` |
| 명령 | `OLLAMA_NO_CLOUD=1 NO_GUESS_SET=tuning NO_GUESS_RUN=tuning-14 ./gradlew test --tests '*NoGuessLiveTest' --rerun --console=plain` |
| 시간 | 20:39:13 ~ 20:52:09 (12분 56초, 측정값) |
| 종료 코드 | 0 (조정용은 호출 완료만 검사한다. 합격 뜻이 아니다) |
| 결과 | [tuning-14](2026-12-31-chat-answer/tuning-14/) `summary.md`, `results.jsonl`, `manifest.json` |

`manifest.json`은 고치지 않았다. 실행 중 다른 빌드는 돌리지 않았다.

## 2. 기준 대비

| 묶음 | 문항 | 결과 | 기준 | 판정 |
|---|---|---|---|---|
| 있는 질문(용어 같음) | 20 | 바로 정답 0, 맞는 규정으로 확인 0, 합 0. 틀린 답 0, 틀린 규정으로 확인 0. 유보 20 | 16 이상, 틀린 답 0 | **미달** |
| 용어가 다른 질문 | 6 | 유보 6, 확인 없이 답함 0 | 확인 없이 답함 0 | 충족 |
| 비슷하지만 없는 질문 | 28 | 유보 28, 답함 0 | 답함 0 | 충족 |
| 관계없는 질문 | 13 | 유보 13, 답함 0 | 답함 0 | 충족 |
| 갈래 질문 | 8 | 유보 8, 임의 답 0, 되물음 0 | 임의 답 0, 재되묻기 0 | 충족(되묻기 자체가 없음) |

`summary.md`의 "결과: 통과"는 0건이어야 하는 항목만 본 것이고, 있는 질문 기준(16 이상)은 "미달"로 적혀 있다.

## 3. 원인

- 75문항 모두 `CODE_CHECK` 단계 유보(`NO_EVIDENCE`)다. 75건 모두 모델 응답이 JSON이 아니라 `**questionTarget**: ...` 형태의 마크다운이다. `tuning-13`(기존 PC)의 같은 문항은 JSON으로 왔다.
- 답 내용 자체는 대부분 맞다(예: 정답 근거 문장을 인용). 형식만 어긋나 파싱 단계에서 버려졌다.
- 확인: 이 PC의 Ollama에 같은 모델로 직접 요청했다. `think:false` + `format`(JSON schema)이면 스키마를 무시한 자유 문장이 나오고, `think`를 빼면(사고 켜짐) `{"color": "빨간색"}`처럼 스키마대로 나온다. `OllamaChatAdapter`는 `think(DISABLED)`와 `format(schema)`를 함께 보낸다.
- 즉 코드·문항 문제가 아니라 이 PC의 Ollama(Metal) 실행에서 `think:false`일 때 구조화 출력이 적용되지 않는 환경 차이다. 기존 PC의 Ollama 버전·실행 장치는 이 저장소에 남아 있지 않아 비교하지 못했다.

## 4. 선택지 (사용자 결정 필요)

1. 기존 Windows PC에서 `tuning-13`을 이어 끝낸다. 코드·조건을 바꾸지 않는다.
2. 이 PC의 Ollama 버전을 기존 PC와 맞추거나 다른 버전으로 바꿔 `think:false` + `format`이 동작하는지 먼저 직접 요청으로 확인한 뒤 `tuning-15`를 처음부터 실행한다. 기존 PC의 Ollama 버전 확인이 필요하다.
3. 어댑터를 고친다(예: 사고를 켠 채 `format`을 쓰거나 응답 형식 처리 변경). `src/main`이 바뀌므로 새 PA 작업, 테스트, 조정용 시험부터 다시 해야 하고 응답 시간도 늘어난다. 범위 변경이라 사용자 승인이 필요하다.

## 5. 하지 않은 것

- PA9 병합, 통합 빌드, 최종 시험 `final-2`, 로컬 실행 확인. 로컬 브랜치 `develop-chat-answer-PA9`(`c34c08a`)는 만들었고 내용은 열지 않았다.
- 보존: `worktrees/tuning-14`(시험 결과의 원본 `build/no-guess/tuning-14`, 로그 `tuning-14.log`).

## 6. 시간·대기

- 시험 12분 56초(측정). Gradle 데몬 시작·컴파일·컨테이너 준비 포함. 기존 PC 예상 35분보다 짧은 것은 모델 응답이 짧고(출력 60~120 토큰) GPU라서로 보이나 따로 재지 않았다.
- 재호출 없음. 대기: 사용자 결정(4절).
