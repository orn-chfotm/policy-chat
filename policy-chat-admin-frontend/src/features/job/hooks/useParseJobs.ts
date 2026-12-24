'use client';

import { useQuery } from '@tanstack/react-query';
import { useRouter } from 'next/navigation';
import { useEffect, useRef } from 'react';
import { useRequest } from '@/shared/hooks/useRequest';
import { fetchParseJobs, retryParseJob } from '../api/job.api';
import { isInProgress, type ParseJob } from '../types/job.types';

const POLL_MS = 2500;

/** 파일별 추출 작업을 본다. 진행 중인 작업이 있을 때만 다시 묻고, 하나씩 끝날 때마다 화면을 새로 그린다. */
export function useParseJobs(postId: number, initialJobs: ParseJob[]) {
  const router = useRouter();
  const { data: jobs, refetch } = useQuery({
    queryKey: ['parse-jobs', postId],
    queryFn: () => fetchParseJobs(postId),
    initialData: initialJobs,
    refetchInterval: (query) => (query.state.data?.some(isInProgress) ? POLL_MS : false),
  });

  const runningCount = jobs.filter(isInProgress).length;
  const previousCount = useRef(runningCount);
  useEffect(() => {
    if (runningCount < previousCount.current) {
      router.refresh();
    }
    previousCount.current = runningCount;
  }, [runningCount, router]);

  const { run, isPending: isRetrying } = useRequest();
  const onRetry = (jobId: number) =>
    run(async () => {
      await retryParseJob(postId, jobId);
      await refetch();
    });

  return { jobs, isParsing: runningCount > 0, refetch, onRetry, isRetrying };
}
