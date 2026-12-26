'use client';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useRouter } from 'next/navigation';
import { useEffect, useRef } from 'react';
import { useRequest } from '@/shared/hooks/useRequest';
import { notify } from '@/shared/lib/notify';
import { fetchIndexingJob, retryIndexingJob } from '../api/job.api';
import { type IndexingJob, isIndexing } from '../types/job.types';

const POLL_MS = 2500;

/**
 * 글의 최근 색인 Job을 본다. 진행 중이면 다시 묻고, 끝나면 화면을 새로 그린다.
 * initialJob은 처음 한 번만 쓴다. 그 뒤의 값은 조회·발행·재시도 응답을 따른다.
 */
export function useIndexingJob(postId: number, initialJob: IndexingJob | null) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const queryKey = ['indexing-job', postId];
  const { data: job } = useQuery({
    queryKey,
    queryFn: async () => {
      const current = queryClient.getQueryData<IndexingJob | null>(queryKey);
      return current ? fetchIndexingJob(current.jobId) : null;
    },
    initialData: initialJob,
    staleTime: Infinity,
    // 화면을 벗어나면 버려, 다시 열 때 서버에서 조회한 값으로 시작한다
    gcTime: 0,
    refetchInterval: (query) => (query.state.data && isIndexing(query.state.data) ? POLL_MS : false),
  });

  const isRunning = job !== null && isIndexing(job);
  const wasRunning = useRef(isRunning);
  const mounted = useRef(false);
  const notifiedJobId = useRef<number | null>(null);
  const jobId = job?.jobId;
  const succeeded = job?.state === 'SUCCESS';

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  /** 이 화면에 머무는 동안 끝난 Job만 알린다. 같은 Job은 한 번만 알린다. */
  const notifyPublished = (id: number) => {
    if (!mounted.current || notifiedJobId.current === id) {
      return;
    }
    notifiedJobId.current = id;
    notify('발행되었습니다.');
  };

  useEffect(() => {
    if (wasRunning.current && !isRunning) {
      router.refresh();
      if (succeeded && jobId !== undefined) {
        notifyPublished(jobId);
      }
    }
    wasRunning.current = isRunning;
  }, [isRunning, succeeded, jobId, router]);

  /** 발행이나 재시도의 응답으로 받은 Job을 이어서 본다. */
  const onStarted = (started: IndexingJob) => {
    queryClient.setQueryData(queryKey, started);
    // 같은 키로 다시 보낸 발행은 이미 끝난 Job을 돌려줄 수 있다. 폴링이 없으므로 바로 새로 그린다
    if (!isIndexing(started)) {
      router.refresh();
      if (started.state === 'SUCCESS') {
        notifyPublished(started.jobId);
      }
    }
  };

  const { run, isPending: isRetrying } = useRequest();
  const onRetry = (jobId: number) => run(async () => onStarted(await retryIndexingJob(jobId)));

  return { job, onStarted, onRetry, isRetrying };
}
