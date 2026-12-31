# 서버 사양·자원·처리량

> 근거: 기술서 v6.0 §25, §26, §27

4절의 로컬 열을 빼고 모두 **운영 환경** 기준이다. 로컬에 적용하지 않는다.

## 1. 서버 사양

전체 100~300명, 정상 동시 질문 10~30건을 가정한다. GPU와 SLA는 부하 시험으로 판정한다.

| 항목 | 최소 운영 후보 | 권장 운영 기준 |
|---|---|---|
| 서버 | 물리 서버 1대 | 물리 서버 1대, GPU 2장 이상 장착 가능 |
| CPU | 24 physical cores | 32~48 physical cores, EPYC/Xeon 계열 |
| RAM | 128GB ECC | 256GB ECC |
| GPU | 24GB × 1 (PoC 후보) | L40S 48GB × 1로 시작, 같은 GPU 추가 가능 |
| NVMe | 2TB (백업 별도) | Enterprise NVMe 3.84TB × 2 / RAID 1 |
| OS / 네트워크 | Ubuntu Server LTS / 1GbE | Ubuntu 24.04 LTS / 10GbE 검토, 내부망 TLS |
| 전원·냉각 | GPU 장착 가능 확인 | 서버 호환/PCIe 슬롯/전원·팬·냉각 확인 |

GPU 48GB 1장이 모든 동시 질문을 보장하지는 않는다. 2장이면 각 Qwen replica를 독립 장치에 할당하는 방식부터 비교한다.

## 2. 자원 예산 (RAM 256GB 기준 초기값)

| 컨테이너 | CPU 후보 (core) | RAM | GPU |
|---|---|---|---|
| Nginx / React | 1~2 | 2GB | - |
| policy-chat-backend | 8 | 16GB | - |
| PostgreSQL | 4~8 | 24GB | - |
| Elasticsearch | 8 | 48GB | - |
| Ollama BGE-M3 | 4~8 | 16GB | CPU 우선 |
| Ollama Qwen | 4~8 | 32GB | 48GB × 1~2 |
| OS / cache / 모니터링 / 여유 | 공유 | 118GB | - |

- backend 값은 기술서의 management-api(4 core, 8GB)와 ai-orchestrator(4 core, 8GB)를 합친 것이다.
- 실제 limit/reservation은 부하 테스트 후 확정한다. CPU 수치는 고정 합계가 아니라 공유/상한 후보다.
- ES heap은 자동 설정을 우선하고, 수동이면 24GB 이하로 둔다. `vm.max_map_count`는 버전별 지침을 따른다.
- 색인·OCR 배치는 저부하 시간에 실행하고 worker 동시도를 제한한다. 질문 처리를 우선한다.
- RAID 1은 백업이 아니다. PostgreSQL·원본·ES snapshot을 외부 저장소에 보관하고 복원을 연습한다.

## 3. 처리량과 목표

평균 답변 300 토큰을 60초 안에 생성한다고 가정한 최소 합산 처리량이다. 실측이 아니며 검색·prefill·대기·검증 시간은 빠져 있다.

| 동시 요청 | 최소 합산 생성 처리량 |
|---|---|
| 10명 | 50 tok/s |
| 30명 | 150 tok/s |
| 50명 | 250 tok/s |
| 100명 | 500 tok/s |
| 300명 | 1,500 tok/s |

| 부하 | 응답 목표 |
|---|---|
| 정상 10~30명 | p95 15~30초 |
| 100명 burst | p95 60초 (가정) |
| 300명 burst | 허용 시간(예: 120초)을 업무부서와 합의한 뒤 시험 |

운영 정책:

- 사용자당 활성 요청 1개(화면에서만 막는다, D-34), bounded queue, timeout/cancel, 대기 표시.
- `NUM_PARALLEL` 4/8/16, context 4K/8K, 9B/35B를 비교한다. 300명을 그대로 parallel로 설정하지 않는다.
- 답변과 색인의 동시 부하를 시험한다. `ollama ps`로 CPU offload/VRAM을 확인한다.
- 목표에 미달하면 context/출력 길이, 9B 품질, `NUM_PARALLEL`, GPU replica, 추론 엔진(vLLM)을 실측 비교한다.

## 4. 질문 응답의 동시 처리

| 값 | 로컬 | 운영(시작값) |
|---|---|---|
| 동시 처리 수 | 1 | 4 |
| 대기열 상한 | 5 | 100 |
| 대기 제한 | 5분 | 60초 |
| 모델 호출 제한 | 5분 | 60초 |

- 자리 하나가 질문 임베딩, 검색, 답변 생성, 검증을 모두 맡는다. 대기열은 들어온 순서대로 처리한다.
- 동시 처리 수는 Ollama의 `OLLAMA_NUM_PARALLEL`을 넘지 않게 한다. 넘으면 Ollama 안에서 다시 줄을 서 대기 시간을 알 수 없다.
- 대기열이 차거나 대기 제한을 넘으면 `CHAT_BUSY`, 모델 호출 제한을 넘으면 `CHAT_TIMEOUT`이다.
- 취소하면 자리는 바로 반환한다. 로컬에서는 Ollama가 다음 답을 시작하기까지 약 15초가 더 걸릴 수 있다.
- 운영 값은 측정하지 않은 시작값이다. 3절의 부하 시험에서 정한다. 로컬에서는 순서와 상한이 지켜지는지만 확인한다.
