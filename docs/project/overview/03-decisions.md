# 기술서와 달라진 결정

> 근거: 사용자 결정(2026-12-22). 기술서 v6.0과 충돌하면 이 문서가 우선한다.

| ID | 결정 | 기술서 v6.0 | 영향 |
|---|---|---|---|
| D-01 | 로컬 답변 생성 모델은 `qwen3.5:4b`. Ollama로 실행하고 HTTP API로 통신 | Qwen 모델은 운영 기준만 기재 | [ai/ollama/01-models](../ai/ollama/01-models.md) |
| D-02 | 업무 Java와 AI Java를 나누지 않는다. 하나의 프로젝트 안에서 DDD 형태로 구분 | 프로젝트·컨테이너 분리, `/internal/**` API(§04, §22) | [architecture/01-system](../architecture/01-system.md), [backend/01-api-contract](../backend/01-api-contract.md), [infra/docker/01-deployment](../infra/docker/01-deployment.md) |
| D-03 | 현재는 사용자 식별 없이 구현한다. SSO·로그인·게시판별 권한은 만들지 않고 네트워크 단에서 제한한다. 추후 사용자 식별이나 관리자 로그인 페이지, SSO 연동이 필요할 수 있다 | 내부 SSO, RBAC(§03, §28) | [quality/01-security](../quality/01-security.md) |
| D-04 | `posts`에 발행자 컬럼(`published_by`)을 추가 | `published_at`만 있음(§11) | [database/postgresql/01-data-model](../database/postgresql/01-data-model.md) |
| D-05 | ES에는 게시판의 글 중 관리자가 선택한 게시글의 청크를 올린다. 청크 버전 관리는 두지 않는다 | 발행 요청한 승인 글을 색인, 버전 관리 없음(§11, §13). 같은 방향 | [backend/03-indexing-and-publication](../backend/03-indexing-and-publication.md) |
| D-06 | 관리자 웹은 Next.js로 만든다. cashnest의 FE 문서를 바탕으로 한다 | React + Vite SPA(§04) | [frontend/01-admin](../frontend/01-admin.md), [infra/docker/01-deployment](../infra/docker/01-deployment.md) |
| D-07 | 채팅은 테스트 용도의 별도 프로젝트(`policy-chat-user-frontend/`)로 만든다. React + Vite, Node 없이 별도 사이트로 배포 | 포털 위젯(§23) | [frontend/02-chat](../frontend/02-chat.md) |
| D-08 | 과거 글(`ARCHIVED`)을 그대로 재발행할 수 있다. 게시판별 발행 글은 하나다 | 새 글로 복제해 다시 승인·발행(§14) | [backend/03-indexing-and-publication](../backend/03-indexing-and-publication.md) |
| D-09 | `chunk_relations`와 드래그 앤 드롭 연결을 MVP에 넣는다. 자동 청킹은 초안이고 관리자가 수정·승인·ES 반영을 결정한다. 답변은 공식 문서의 확실한 근거로만 한다 | `chunk_relations`는 선택(§11), 고급 D&D는 후속(§29) | [backend/02-post-and-chunking](../backend/02-post-and-chunking.md), [ai/rag/01-query](../ai/rag/01-query.md) |
| D-10 | 게시판 생성·조회, 글·청크 조회, 파싱 상태 조회, 색인 재시도 API를 추가한다 | API 표에 없음(§22) | [backend/01-api-contract](../backend/01-api-contract.md) |
| D-11 | 로컬은 app·PostgreSQL·ES를 하나의 Compose 프로젝트에서 목적별 컨테이너로 실행하고, Ollama는 개발 PC의 것을 쓴다. 로컬 임베딩은 `bge-m3` | 운영 배포만 기재(§24) | [infra/docker/01-deployment](../infra/docker/01-deployment.md) |
| D-12 | 코드 폴더는 `policy-chat-backend/`, `policy-chat-admin-frontend/`(관리자), `policy-chat-user-frontend/`(채팅)이다. BE/FE 구현 규칙은 cashnest 문서를 바탕으로 각 폴더의 `.claude/rules/`에 둔다 | 폴더 구성 없음 | [docs/README](../../README.md) |
