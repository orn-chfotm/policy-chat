# Docker 배포

> 근거: 기술서 v6.0 §04, §24 · 로컬 모델은 사용자 지시(2026-12-22)

1~2절은 **운영 환경** 기준이다. 로컬은 3절을 본다.

## 1. 컨테이너

| 컨테이너 | 내부 포트 | 지속 데이터 / 역할 |
|---|---|---|
| nginx | 443 (사내망 공개) | TLS 인증서, 외부 진입점 |
| policy-chat-admin-frontend | 3000 | 관리자 Next.js(Node). 기술서의 정적 빌드 대신 Node 컨테이너가 필요하다 |
| policy-chat-backend | 8080 | 원본 파일 볼륨, 설정·메트릭. 업무/AI 단일 프로젝트라 기술서의 8081(ai-orchestrator)은 쓰지 않는다 |
| postgres | 5432 | pgdata, 외부 백업 |
| elasticsearch | 9200 | esdata, 외부 백업 |
| ollama-embedding / ollama-llm | 11434 / 11434 | 각각 독립 모델 볼륨. Docker DNS 이름으로 구분 |
| prometheus / grafana OSS | 9090 / 3000 | 메트릭 / 대시보드(관리망 제한) |

사용자 채팅 화면(policy-chat-user-frontend)은 컨테이너로 만들지 않고 정적 파일로 배포한다(D-39).

ES·PostgreSQL·Ollama 포트는 사내 사용자에게 publish하지 않는다.

## 2. Compose 발췌 (GPU 1장, 내부망)

완성 파일이 아니라 구조 발췌다.

```yaml
services:
  ollama-embedding:
    image: ollama/ollama:${OLLAMA_PINNED_TAG}
    environment: {OLLAMA_NO_CLOUD: "1", OLLAMA_MAX_LOADED_MODELS: "1"}
    volumes: [embedding_models:/root/.ollama]
    networks: [ai-internal]
  ollama-llm:
    image: ollama/ollama:${OLLAMA_PINNED_TAG}
    environment: {OLLAMA_NO_CLOUD: "1", OLLAMA_CONTEXT_LENGTH: "8192",
      OLLAMA_NUM_PARALLEL: "4", OLLAMA_MAX_LOADED_MODELS: "1"}
    volumes: [llm_models:/root/.ollama]
    networks: [ai-internal]
    # GPU profile: gpus: all (1장 구성 예시; 2장 시 개별 device 지정)
```

실제 파일에 추가할 것: networks/volumes 선언, healthcheck, restart, CPU/memory 제한, 비밀 주입, TLS, NVIDIA Container Toolkit/GPU 장치 지정, egress 차단.

## 3. 로컬 환경

하나의 Compose 프로젝트에서 목적별 컨테이너로 나눠 실행한다. Ollama와 채팅 화면은 개발 PC에서 실행한다.

| 대상 | 실행 |
|---|---|
| policy-chat-backend | 컨테이너 |
| policy-chat-admin-frontend (관리자) | 컨테이너 |
| policy-chat-user-frontend (테스트용 채팅) | 개발 PC. Vite |
| PostgreSQL | 컨테이너, 데이터 볼륨 분리 |
| Elasticsearch | 컨테이너, Nori 플러그인 설치, 데이터 볼륨 분리 |
| Ollama | 개발 PC. `qwen3.5:4b`(답변), `bge-m3`(임베딩) |

- 임베딩용 Ollama 주소는 환경 변수 `OLLAMA_EMBEDDING_URL`로 넣는다. 답변 생성용 주소는 `OLLAMA_LLM_URL`로 넣는다. 로컬은 두 값이 같고, 운영은 `http://ollama-llm:11434`다.

  | 실행 방식 | 값 |
  |---|---|
  | PC에서 backend를 직접 실행 | 로컬 프로파일의 기본값 `http://localhost:11434` |
  | 로컬 Compose | `docker-compose.yml`이 `http://host.docker.internal:11434`를 넣는다. 컨테이너 안의 `localhost`는 개발 PC가 아니다 |
  | 운영 | 기본값 없음. `http://ollama-embedding:11434`를 넣는다 |

- 채팅 사이트의 주소는 환경 변수 `CHAT_ALLOWED_ORIGINS`(쉼표로 구분)로 넣는다. 공통 모듈을 넣은 사이트가 backend와 주소가 다르면 그 주소도 더한다. 로컬 프로파일의 기본값은 `http://localhost:5173`(Vite), 운영은 기본값이 없다. 비어 있으면 모두 거절한다.
- 포트는 `127.0.0.1`에만 연다. ES도 Basic 라이선스로 실행한다.
- 루트의 `docker-compose.yml`에 backend, 관리자 화면, PostgreSQL, Elasticsearch가 있다. 채팅 화면은 넣지 않는다.
- 관리자 화면이 `/api`를 넘길 backend 주소(`BE_INTERNAL_URL`)는 이미지를 빌드할 때 정해진다. 바꾸면 다시 빌드한다.
- 올린 PDF 원본은 `post-files` 볼륨(`/data/files`)에 둔다.
- ES 인증은 로컬에서만 끈다.

```text
.env.example을 .env로 복사하고 DB_PASSWORD를 채운다
docker compose up -d --build --wait
http://localhost:<BACKEND_PORT>/actuator/health 가 UP인지 확인한다
http://localhost:<ADMIN_PORT> 에서 관리자 화면을 연다
```

[infra/server/01-capacity](../server/01-capacity.md)의 사양·예산·목표를 로컬에 적용하지 않는다.
