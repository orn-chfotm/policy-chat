# 기술서와 달라진 결정

> 근거: 사용자 결정(D-01~D-12는 2026-12-22, D-13~D-19는 2026-12-23, D-20~D-29는 2026-12-24, D-30~D-31은 2026-12-26, D-32~D-33은 2026-12-27, D-34~D-37은 2026-12-28, D-38부터 2026-12-29). 기술서 v6.0과 충돌하면 이 문서가 우선한다.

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
| D-13 | 챗봇은 게시판을 기준으로 검색하지 않는다. 게시판에서 ES로 올라간 청크를 기준으로 답한다. 게시판 상태(`boards.status`)는 검색에 영향을 주지 않는다 | 게시판별 활성 글로 검색 범위 계산(§15, §19) | [ai/rag/01-query](../ai/rag/01-query.md). ES에 두는 범위는 D-24 |
| D-14 | 관리자 게시판, 업로드 파일의 텍스트 추출, 연관 청크 연결 등 관리자 기능을 먼저 만들고, 그다음 ES 연결과 색인을 만든다 | 1~3주차에 나눠 병행(§29) | 작업 순서 |
| D-15 | 상태 값과 컬럼 길이: 게시판 `ACTIVE`/`INACTIVE`, 파싱 `PENDING`/`RUNNING`/`SUCCEEDED`/`FAILED`, 게시판 이름 100자, 게시글·청크 제목 200자, 청크 본문 `text` | 값 없음(§11) | [database/postgresql/01-data-model](../database/postgresql/01-data-model.md) |
| D-16 | 초안 청크는 조 단위, 조가 없는 문서는 페이지 단위로 나눈다. 장·절은 `GROUP`이다 | 300~800 토큰은 시작 후보(§10) | [backend/02-post-and-chunking](../backend/02-post-and-chunking.md) |
| D-17 | 업로드 제한은 파일당 20MB·300페이지, 게시글당 10개다 | 값 없음(§22) | [backend/01-api-contract](../backend/01-api-contract.md) |
| D-18 | 연관 청크(`chunk_relations`)는 드래그가 아니라 버튼으로 대상과 종류(공통/예외/참조)를 골라 연결한다 | 조작 방식 없음(§09) | [frontend/01-admin](../frontend/01-admin.md) |
| D-19 | PDF 해석은 파일마다 메모리·시간 제한을 둔 별도 Java 프로세스에서 한다 | "parser 격리"만 기재(§28) | [quality/01-security](../quality/01-security.md) |
| D-20 | 관리자 편집 화면은 사용자가 전달한 [이미지](../../../docs/reference/design/want_editor_degin.png)를 따른다. 왼쪽 메뉴, 가운데 원본 PDF, 오른쪽 청크 카드다. 메뉴는 동작하는 문서 관리와 에디터 검수만 두고, 주 버튼은 ES 연결 전까지 승인이다. 계층과 연관 연결은 카드 안에서 한다 | 화면 구성 없음 | [frontend/01-admin](../frontend/01-admin.md) |
| D-21 | 청크별 검수 상태와 완료율은 두지 않는다. 청크는 각각 고치고 승인은 게시글 전체에 한다 | 검수 상태 없음(§11). 같은 방향 | [frontend/01-admin](../frontend/01-admin.md) |
| D-22 | 청크를 고친 뒤 포커스가 나가면 저장할지 묻고, 취소하면 고치기 전으로 되돌린다 | 없음 | [frontend/01-admin](../frontend/01-admin.md) |
| D-23 | 게시글 제목 수정, 파일 삭제, 추출 재시도, 게시판 상태 변경 API를 추가한다 | API 표에 없음(§22) | [backend/01-api-contract](../backend/01-api-contract.md) |
| D-24 | ES에는 발행 중인 글의 청크만 둔다. 마지막 규정이 기준이므로 이전 규정은 ES에 두지 않는다 | 전환 후 이전 글의 ES 문서 삭제(§14). 같은 방향 | [backend/03-indexing-and-publication](../backend/03-indexing-and-publication.md) |
| D-25 | 승인 요청에도 `updatedAt`을 받아, 화면을 연 뒤 바뀐 글이면 409로 거부한다 | 동시 편집 검사는 청크 저장에만 있음(§22) | [backend/01-api-contract](../backend/01-api-contract.md) |
| D-26 | 임베딩 모델의 입력 한도를 넘는 청크는 자르거나 나누지 않고 발행을 실패시킨다. 어느 청크인지 알린다 | 처리 방식 없음 | [backend/03-indexing-and-publication](../backend/03-indexing-and-publication.md) |
| D-27 | 색인 Job의 실행 값은 제안값으로 시작하고 실측한 뒤 설정으로 조정한다. 임베딩 제한 시간은 실측 뒤 5분으로 조정했다 | 값 없음(§15) | [backend/03-indexing-and-publication](../backend/03-indexing-and-publication.md) 6절 |
| D-28 | 승인과 발행은 버튼을 나눈다. 승인하면 같은 자리의 버튼이 발행으로 바뀌고 진행률과 오류도 그 자리에 보인다. 시안은 따로 만들지 않는다 | 화면 구성 없음 | [frontend/01-admin](../frontend/01-admin.md) |
| D-29 | 임베딩 입력 한도는 8,192토큰이다. Ollama 기본값(2,048토큰) 대신 모델의 원래 한도를 쓴다 | 값 없음 | [ai/ollama/01-models](../ai/ollama/01-models.md) 3절 |
| D-30 | Repository는 JPA 기본 기능(`findById`·`save`·`deleteById`·파생 쿼리·엔티티 메서드 + dirty checking)을 1순위로 쓴다. 직접 쿼리(`@Query`·QueryDSL)는 복잡한 조회 조건, 1:N의 N+1 개선, JOIN·SELECT 직접 명시, 여러 행 벌크 수정, 동시성 제어용 조건부 update·잠금, 동시에 지워질 수 있는 행의 멱등 삭제, DB 전용 문법(native)일 때만 쓴다. 직접 쿼리 중 조건이 고정이면 `@Query`, 동적이거나 조건 식을 재사용하면 QueryDSL(`where` 다중 파라미터 또는 `BooleanBuilder`)을 쓴다(2026-12-26 개정) | 쿼리 작성 방식 없음 | [BE Repository 규칙](../../../policy-chat-backend/.claude/rules/persistence/01-repository.md) |
| D-31 | 사용자 API의 수정·삭제 대상이 없으면(조회 결과 없음, 영향 행 0건) 0건으로 넘기지 않고 `ApplicationException`으로 `FailResponse`를 돌려준다. 코드는 `<DOMAIN>_UPDATE_FAILED`·`<DOMAIN>_DELETE_FAILED`, 상태는 404, 화면은 message를 오류 알림으로 보여준다. 색인 Worker 내부의 0건(소유권 상실, 멱등 삭제)은 정상 신호라 예외로 바꾸지 않는다(2026-12-26) | 처리 방식 없음 | [BE Repository 규칙](../../../policy-chat-backend/.claude/rules/persistence/01-repository.md) 6절, [예외](../../../policy-chat-backend/.claude/rules/exception/01-exception.md) |
| D-32 | 게시글을 완전 삭제할 수 있다. 발행 중인 글, 그 글의 색인 Job이 진행 중인 글, 텍스트 추출이 대기·진행 중인 글은 409로 막고 나머지(`DRAFT`·`APPROVED`·`ARCHIVED`)는 지운다. 청크·출처·연관·파일 기록·추출 Job·색인 Job을 함께 지우고, 다른 글이 쓰지 않는 원본 PDF는 커밋 뒤 지운다. 이 글을 복제한 글은 남기고 원본 표시(`source_post_id`)만 비운다. 지운 과거 글은 다시 발행할 수 없다(D-08). 커밋 뒤 파일·ES 정리가 실패해도 성공으로 응답하고 서버 로그만 남긴다. 휴지통·복원은 두지 않는다 | 삭제 기능 없음 | [backend/01-api-contract](../backend/01-api-contract.md), [database/postgresql/01-data-model](../database/postgresql/01-data-model.md) 6절, [frontend/01-admin](../frontend/01-admin.md) |
| D-33 | 게시글 복제는 확인을 받은 뒤 실행한다. 제목 "'<제목>' 글을 새 게시글로 복제할까요?", 설명 "제목, 파일, 청크를 그대로 가진 작성 중 글을 만들고 편집 화면으로 이동합니다. 원본 글은 바뀌지 않습니다.", 확인 버튼 "복제" | 없음 | [frontend/01-admin](../frontend/01-admin.md) |
| D-34 | 질문 응답은 SSE로 진행 상태를 보내고 검증이 끝난 답을 한 번에 보낸다. 이전 대화는 받지도 넘기지도 않는다. 여러 갈래면 `NEEDS_CLARIFICATION`과 선택지를 돌려주고, 고른 청크를 원래 질문과 함께 다시 받는다. 근거가 상충하면 답 없이 어긋나는 근거 원문을 보인다. 한 사람의 동시 질문은 화면에서만 막는다 | 상태 세 개, history 전달(§22, §23) | [backend/01-api-contract](../backend/01-api-contract.md) 4절, 5절 |
| D-35 | 문서에서 찾지 못했거나 관계없는 질문에는 예상해서 답하지 않는다. 점수 하한, 모델 판정, 코드 검사 중 하나라도 통과하지 못하면 `NO_EVIDENCE`다. 여러 갈래면 되묻고, 고른 청크와 그 관련 청크만으로 답한다. 관련 청크는 ES에서 읽고 활성 글은 PostgreSQL로 확인한다 | 근거 부족 기준과 확장 조회 위치 없음 | [ai/rag/01-query](../ai/rag/01-query.md) 5절, 7절, 8절 |
| D-36 | 질문 응답의 동시 처리 수, 대기열, 제한 시간과 로컬 모델의 실행 값은 아래 문서의 시작값을 쓰고 실측한 뒤 설정으로 조정한다. 로컬은 한 번에 한 질문을 처리한다 | 값 없음(§25, §27), 운영 예시만 있음(§21) | [infra/server/01-capacity](../infra/server/01-capacity.md) 4절, [ai/ollama/01-models](../ai/ollama/01-models.md) 4절 |
| D-37 | 채팅은 발행 중인 글의 원본 파일만 여는 전용 경로를 쓴다. 관리자용 파일 API는 바꾸지 않는다. CORS는 질문 API에만, 설정한 채팅 주소에만 연다 | 채팅 전용 경로 없음(§22) | [backend/01-api-contract](../backend/01-api-contract.md), [quality/01-security](../quality/01-security.md) |
| D-38 | 질문과 근거의 용어가 다르거나 모델이 적은 대상이 원문에 없으면 바로 답하지 않고, 문서에 있는 용어나 제목을 알려 그 내용을 볼지 먼저 확인한다. 인용이나 숫자가 원문과 맞지 않는 답은 확인하지 않고 `NO_EVIDENCE`다. 같은 제도인지는 사용자가 판단한다. 모델은 질문의 대상과 근거의 대상을 적고 비교는 코드가 한다. 확인하면 답을 만들지 않고 문서 원문을 보인다. 동의어 사전을 모델에 전달하는 기능은 후속으로 남긴다 | 용어가 다를 때의 규칙 없음 | [ai/rag/01-query](../ai/rag/01-query.md) 7절, [ai/ollama/01-models](../ai/ollama/01-models.md) 4절, 5절, [backend/01-api-contract](../backend/01-api-contract.md) 4절, [overview/01-overview](01-overview.md) 5절 |
| D-39 | 채팅의 통신, 입력 폼, 응답 폼, 이벤트를 프레임워크를 쓰지 않는 공통 모듈로 만든다. React·Next는 연결 컴포넌트로, JSP·Thymeleaf는 빌드한 파일로 넣는다. HTML 구조, class 이름, 상태 값, 이벤트는 고정하고 CSS와 위치만 바꾼다. 사용자 화면은 Docker 컨테이너로 만들지 않고 로컬은 Vite, 배포는 정적 파일로 한다 | 포털 위젯(§23) | [frontend/02-chat](../frontend/02-chat.md), [infra/docker/01-deployment](../infra/docker/01-deployment.md) |
