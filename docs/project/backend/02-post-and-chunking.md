# 게시글 작성·복제·청킹

> 근거: 기술서 v6.0 §05, §08, §09, §10, §15 · 변경: [overview/03-decisions](../overview/03-decisions.md) D-08, D-09

## 1. 흐름

```text
파일 업로드/직접 입력 → 텍스트 추출·자동 청킹 (초안) → 관리자 수정·연결 → 승인 (내용 동결) → 발행 선택 (ES 반영)
```

**자동 청킹은 초안이고 내용의 최종 책임은 관리자에게 있다.** 높은 성능의 모델을 쓸 수 없으므로 청킹을 AI에 맡기지 않는다. 관리자가 필요하면 고치고, 승인과 ES 반영을 직접 선택한다.

승인 뒤의 색인·발행은 [backend/03-indexing-and-publication](03-indexing-and-publication.md)를 따른다.

## 2. 단계별 규칙

| 단계 | 규칙 |
|---|---|
| 신규 작성 | PDF 업로드(여러 파일 가능) 또는 직접 기입. 파일별 metadata, page, 원본 hash 저장 |
| 전체 복제 | 새 `post_id`와 모든 새 `chunk_id` 발급, 부모·관계·출처 재매핑. 상세는 [database/postgresql/01-data-model](../database/postgresql/01-data-model.md) 4절 |
| 자동 청킹 | Java PDFBox / Tabula-java. 조·항·호·별표·표를 보존 |
| 계층 편집 | 드래그 앤 드롭으로 부모-자식과 순서를 연결(`parent_id`·`sort_order`). 순환 금지, 다른 글의 부모 금지. 필요하면 분할·병합 |
| 관계 연결 | 함께 읽어야 할 청크를 관리자가 청킹 화면에서 연결(`chunk_relations`). 같은 글 안에서만 가능 |
| 검수 | PDF.js로 원문·페이지·표 대조 |
| 승인 | 파싱 작업 완료와 유효성 검사가 필수. 승인하면 내용 동결 |

- 여러 PDF와 직접 입력을 하나의 게시글로 편집한다.
- DRAFT만 편집할 수 있다. 승인·발행된 글의 수정이 필요하면 새 글로 전체 복제한다. 내용을 고치지 않는 과거 글은 복제 없이 다시 발행할 수 있다.
- 게시글 간 변경점 비교는 하지 않는다. 복제는 편집 편의를 위한 새 글 생성 기능이다.

## 3. 청크 크기 (시작 후보)

| 항목 | 값 |
|---|---|
| 청크 크기 | 300~800 토큰 |
| 긴 조항 overlap | 50~100 토큰 |

확정값이 아니다. 어느 tokenizer로 세는지는 기술서에 없다([overview/02-open-questions](../overview/02-open-questions.md) Q-13).

## 4. 청크 유형과 임베딩 대상

| 유형 | 임베딩 | 조건 |
|---|---|---|
| 게시판 이름 / 게시글 제목 | 별도 안 함 | 메타데이터 또는 임베딩 입력의 문맥으로 포함 |
| `GROUP`(내용 없는 카테고리) | 아니요 | PostgreSQL 트리와 breadcrumb metadata로만 관리 |
| `CONTENT` / `TABLE` | 예 | 규정 원문·표 머리글·단위·출처 보존 |
| `COMMON_RULE` / `EXCEPTION` | 예 | 공통 절차와 예외를 실제 검색 대상으로 색인 |
| 내용이 있는 부모 노드 | 예 | 자체 규정 본문이 있을 때만 |

## 5. 파서

| 대상 | 도구 | 범위 |
|---|---|---|
| 텍스트 기반 PDF | PDFBox | MVP |
| PDF 표 | Tabula-java | MVP. PDFBox 의존성 버전 충돌과 표 품질을 테스트 |
| HWP / HWPX | hwplib / ZIP + StAX | 후속 |
| 스캔 PDF OCR | Tesseract(kor/eng) | 후속 |

상용 한컴 SDK나 PDF 변환 API는 쓰지 않는다. 청킹에 Qwen을 쓰지 않는다.

파서 보안(악성 PDF/ZIP/XML 처리 제한, parser 격리)은 [quality/01-security](../quality/01-security.md)를 따른다.
