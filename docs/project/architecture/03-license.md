# 라이선스 정책

> 근거: 기술서 v6.0 §05, §06

## 1. 기준

- "무료"는 회사 내부 운영에 라이선스 구독료가 필요 없다는 뜻이다. 모든 코드가 같은 오픈소스 라이선스라는 뜻이 아니다.
- 클라우드·상용 지원·구독 플랜은 쓰지 않는다. 필수 소프트웨어 구독료 0원이 목표이며 하드웨어·전력·운영비는 별도다.
- LGPL/AGPL/GPL과 제3자 저작권 고지 등 사용 조건을 지킨다.
- 아래 표는 설계 단계의 직접 의존성 검토다. 하위 의존성 전체를 인증한 것이 아니며, 실제 Maven/npm lock 확보 후 감사한다.

## 2. 앱·문서

| 라이브러리 | 라이선스 | 조건 |
|---|---|---|
| Eclipse Temurin OpenJDK 21 | GPLv2 + Classpath Exception | Oracle JDK 21 대신 사용 |
| Spring Boot / Security / Data / AI | Apache 2.0 | 호환 GA, 무료 OSS 보안 업데이트 가능 버전 |
| Hibernate ORM | LGPL 2.1 또는 Apache 2.0(버전별) | 선택 버전의 LICENSE/NOTICE 확인 |
| Elastic Java Client | Apache 2.0 | ES 서버와 호환되는 공식 클라이언트 |
| PostgreSQL JDBC | BSD 계열 | 공식 드라이버 |
| Flyway OSS | Apache 2.0 | OSS core + PostgreSQL 모듈. 상용 CLI/Enterprise 제외 |
| React / Vite / TanStack Query / dnd-kit | MIT | 유료 UI 컴포넌트 불필요 |
| TypeScript / PDF.js | Apache 2.0 | - |
| PDFBox / hwplib / Tesseract | Apache 2.0 | 공식 라이브러리 및 kor/eng OCR 데이터 |
| Tabula-java | MIT | PDFBox 버전 충돌/표 품질 테스트 |
| HWPX ZIP / StAX, 자체 청킹 | OpenJDK / 자체 코드 | 상용 한컴 SDK 불필요 |

기술서 검토에 없던 라이브러리는 도입할 때 라이선스를 확인한다: Next.js, Axios, Tailwind CSS, shadcn/ui, Vitest, React Testing Library, QueryDSL(openfeign 포크), springdoc-openapi, Lombok.

## 3. AI·인프라·QA

| 소프트웨어 | 라이선스 | 조건 |
|---|---|---|
| Elasticsearch / Nori | ELv2 기본 배포 + Basic | 내부 무료 운영, Trial 금지. Apache 2.0 제품으로 간주하지 않음 |
| Ollama | MIT | 로컬 API + `OLLAMA_NO_CLOUD=1` |
| BGE-M3 / Qwen3.5-9B | MIT / Apache 2.0 | 공식 모델 및 양자화 tag별 LICENSE 확인 |
| Ubuntu / Docker Engine / Compose | OSS / 기본 무료 | **Docker Desktop 미사용.** Ubuntu Pro·유료 지원은 별도 |
| PostgreSQL / Nginx OSS | PostgreSQL / BSD 계열 | Nginx Plus 제외 |
| Prometheus / Grafana OSS | Apache 2.0 / AGPLv3 | Enterprise/Cloud 제외 |
| JUnit / Spring Boot Test | EPL 2.0 계열 / Apache 2.0 | 공식 테스트 모듈 |
| Testcontainers / Playwright | MIT / Apache 2.0 | Linux Docker Engine 활용, Testcontainers Cloud 제외 |
| k6 OSS / Locust / vLLM(후보) | AGPLv3 / MIT / Apache 2.0 | 로컬 부하 시험 및 선택 추론 엔진 |

로컬용 `qwen3.5:4b`의 라이선스는 기술서에 없으므로 공식 모델 페이지에서 확인한다.

기술서는 운영 서버에서 Docker Desktop을 쓰지 않는다. 로컬 개발 PC(Windows)에서 Docker Desktop을 쓴다면 회사 규모에 따라 유료 구독이 필요할 수 있으므로 [구독 조건](https://docs.docker.com/subscription-billing/desktop-license/)을 확인한다.

## 4. 릴리스 체크

- SBOM(CycloneDX/SPDX): Maven, npm lock, OS/컨테이너 이미지, OCR/모델 weights, GPU 드라이버·toolkit의 라이선스·취약점을 검토하고 LICENSE/NOTICE를 유지한다.
- CI는 승인된 artifact와 digest만 허용한다.
- `GET /_license` 결과가 `type=basic`, `status=active`인지 확인한다.
