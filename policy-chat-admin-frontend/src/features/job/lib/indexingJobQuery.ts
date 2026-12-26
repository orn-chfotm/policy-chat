import type { QueryClient } from '@tanstack/react-query';
import { fetchIndexingJob } from '../api/job.api';
import { type IndexingJob, isIndexing } from '../types/job.types';

export const POLL_MS = 2500;

export const indexingJobKey = (postId: number) => ['indexing-job', postId] as const;

/**
 * 글의 최근 색인 Job 조회 설정. 감시기와 글 화면이 같은 키·같은 설정을 쓴다.
 * 조회는 감시기만 한다. 글 화면은 `enabled: false`로 같은 캐시를 읽기만 한다.
 * 캐시에 Job이 있으면 그 jobId를 따르고(재시도·새 발행), 없으면 fallbackJobId로 처음 조회한다.
 */
export function indexingJobQuery(queryClient: QueryClient, postId: number, fallbackJobId?: number) {
  const queryKey = indexingJobKey(postId);
  return {
    queryKey,
    queryFn: async () => {
      const current = queryClient.getQueryData<IndexingJob | null>(queryKey);
      const jobId = current?.jobId ?? fallbackJobId;
      return jobId === undefined ? null : fetchIndexingJob(jobId);
    },
    staleTime: Infinity,
    // 보는 곳이 없으면 버려, 다시 열 때 서버에서 조회한 값으로 시작한다
    gcTime: 0,
    // 확인이 실패해도 다음 주기에 다시 묻는다. 끝난 Job이면 멈춘다
    retry: false,
    refetchInterval: (query: { state: { data: IndexingJob | null | undefined } }) =>
      query.state.data && !isIndexing(query.state.data) ? false : POLL_MS,
  };
}
