---
paths:
  - "src/**/*.{ts,tsx}"
---

# 데이터 조회와 요청

> 응답 형식: [BE 응답 문서](../../../../policy-chat-backend/.claude/rules/api/01-response.md)

| 상황 | 방식 |
|---|---|
| 첫 화면 목록·상세 | Server Component + `serverGet` |
| 저장·승인·발행 등 이벤트 | Axios + `useRequest` |
| 파싱·색인 Job 진행률 | TanStack Query 폴링 |

## 1. 서버 조회
1. `shared/api/server.ts`의 `serverGet` 한곳을 거친다. `BE_INTERNAL_URL`로 backend를 직접 부르고 자기 Next.js의 `/api`를 다시 부르지 않는다.
2. `cache: 'no-store'`로 조회한다. 발행 상태가 오래된 값으로 보이지 않아야 한다.
3. 4xx는 값으로 돌려주고 5xx는 던져 `error.tsx`가 처리한다.
4. 목록의 필터는 URL에 담는다.

```ts
export type ServerResult<T> =
  | { ok: true; data: T }
  | { ok: false; status: number; error: FailResponse };
```

## 2. 브라우저 요청
1. `shared/api/client.ts`의 Axios 인스턴스와 상대 경로 `/api`를 쓴다.
2. 호출 함수는 `xxx.api.ts`에 두고 `data`를 반환한다. alert와 화면 이동은 하지 않는다.
3. 이벤트로 시작하는 요청은 공통 훅 `useRequest`로 실행한다. 요청 중 상태, 연속 클릭 방지(`useRef`), 공통 오류 처리를 맡는다.
4. 변경 후에는 `router.refresh()`로 서버에서 다시 그린다. `window.location.reload()`는 쓰지 않는다.
5. 발행 요청에는 `Idempotency-Key`를 넣는다. 같은 시도를 다시 보낼 때는 같은 값을 쓴다.

```ts
const onApprove = () =>
  run(async () => {
    await approvePost(postId);
    router.refresh();
  });
```

## 3. Job 폴링
- 간격은 2.5초에서 시작한다. 색인 Job은 `SUCCESS`·`FAILED`, 추출 Job은 `SUCCEEDED`·`FAILED`가 되면 멈춘다.
- 끝나면 `router.refresh()`로 게시글 상태를 다시 그린다.
- 색인 Job의 진행률은 `processed / total`로 표시한다. 두 Job 모두 실패하면 단계와 오류, 재시도 버튼을 보인다.
- 색인 Job은 루트 레이아웃의 감시기(`useIndexingWatcher`) 한 곳만 폴링한다. 화면은 `registerWatch`나 `watchSilentlyIfAbsent`로 Job을 감시 목록에 올리고, 같은 쿼리 키를 `enabled: false`로 읽기만 한다.
- 추출 Job은 글 화면(`useParseJobs`)이 직접 폴링한다.

```ts
// 색인 Job: 감시기가 폴링한다
useQueries({
  queries: entries.map(({ postId, jobId }) => indexingJobQuery(queryClient, postId, jobId)),
});

// 색인 Job: 글 화면은 같은 캐시를 읽기만 한다
useQuery({ ...indexingJobQuery(queryClient, postId), initialData: initialJob, enabled: false });

// 추출 Job: 글 화면이 폴링한다
useQuery({
  queryKey: ['parse-jobs', postId],
  queryFn: () => fetchParseJobs(postId),
  initialData: initialJobs,
  refetchInterval: (query) => (query.state.data?.some(isInProgress) ? POLL_MS : false),
});
```

TanStack Query는 폴링에만 쓴다. 첫 화면 조회까지 옮기면 서버 조회와 캐시가 겹친다.
