'use client';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useRouter } from 'next/navigation';
import { useEffect, useRef } from 'react';
import { useRequest } from '@/shared/hooks/useRequest';
import { retryIndexingJob } from '../api/job.api';
import { announceIndexingResult, type PostLabel } from '../lib/announceIndexingResult';
import { indexingJobKey, indexingJobQuery } from '../lib/indexingJobQuery';
import { registerWatch, watchSilentlyIfAbsent } from '../lib/indexingWatchStore';
import { type IndexingJob, isIndexing } from '../types/job.types';

/**
 * 글의 최근 색인 Job을 본다. 끝나면 글 화면을 새로 그린다.
 * Job 조회와 완료 알림은 레이아웃의 감시기가 한다. 이 훅은 같은 캐시를 읽기만 한다.
 * initialJob은 처음 한 번만 쓴다. 그 뒤의 값은 감시기·발행·재시도 응답을 따른다.
 *
 * @param label 알림 문구에 쓰는 게시판 이름과 글 제목
 */
export function useIndexingJob(postId: number, initialJob: IndexingJob | null, label: PostLabel) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const { data: job } = useQuery({
    ...indexingJobQuery(queryClient, postId),
    initialData: initialJob,
    enabled: false,
  });

  const isRunning = job !== null && isIndexing(job);
  const wasRunning = useRef(isRunning);
  const { boardName, title } = label;

  // 이 화면을 열었을 때 이미 진행 중인 Job(다른 탭이 시작)도 끝나면 화면을 갱신해야 하므로 알림 없이 따라간다
  const runningJobId = isRunning ? job.jobId : null;
  useEffect(() => {
    if (runningJobId !== null) {
      watchSilentlyIfAbsent({ postId, jobId: runningJobId, boardName, title });
    }
  }, [postId, runningJobId, boardName, title]);

  useEffect(() => {
    if (wasRunning.current && !isRunning) {
      router.refresh();
    }
    wasRunning.current = isRunning;
  }, [isRunning, router]);

  /** 발행이나 재시도의 응답으로 받은 Job을 이어서 본다. */
  const onStarted = (started: IndexingJob) => {
    queryClient.setQueryData(indexingJobKey(postId), started);
    if (isIndexing(started)) {
      registerWatch({ postId, jobId: started.jobId, boardName, title, notify: true });
      return;
    }
    // 같은 키로 다시 보낸 발행은 이미 끝난 Job을 돌려줄 수 있다. 폴링이 없으므로 바로 알리고 새로 그린다
    announceIndexingResult({ boardName, title }, started.state === 'SUCCESS' ? 'SUCCESS' : 'FAILED');
    router.refresh();
  };

  const { run, isPending: isRetrying } = useRequest();
  const onRetry = (jobId: number) => run(async () => onStarted(await retryIndexingJob(jobId)));

  return { job, onStarted, onRetry, isRetrying };
}
