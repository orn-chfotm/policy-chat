'use client';

import { useQueries, useQueryClient } from '@tanstack/react-query';
import { isAxiosError } from 'axios';
import { useEffect, useSyncExternalStore } from 'react';
import { HttpStatus } from '@/shared/api/httpStatus';
import { announceIndexingResult } from '../lib/announceIndexingResult';
import { indexingJobKey, indexingJobQuery } from '../lib/indexingJobQuery';
import { takeWatch, watchStore } from '../lib/indexingWatchStore';
import { isIndexing } from '../types/job.types';

/**
 * 이 탭에서 시작한 색인 Job을 어느 화면에 있든 끝까지 확인한다. 앱에 한 번만 둔다.
 * Job 조회는 이 훅만 한다. 글 화면은 같은 캐시를 읽고 끝나면 화면을 새로 그린다.
 * 끝난 항목은 목록에서 빼는 일과 알림을 같은 곳에서 처리해 한 번만 알린다.
 */
export function useIndexingWatcher() {
  const queryClient = useQueryClient();
  const entries = useSyncExternalStore(watchStore.subscribe, watchStore.get, watchStore.getServer);
  const results = useQueries({
    queries: entries.map(({ postId, jobId }) => indexingJobQuery(queryClient, postId, jobId)),
  });

  useEffect(() => {
    results.forEach((result, index) => {
      const entry = entries[index];
      if (!entry) {
        return;
      }
      if (isAxiosError(result.error) && result.error.response?.status === HttpStatus.NOT_FOUND) {
        // 없어진 Job은 조용히 뺀다. 글 화면이 같은 Job을 다시 따라가지 않게 캐시도 비운다
        takeWatch(entry.postId);
        queryClient.setQueryData(indexingJobKey(entry.postId), null);
        return;
      }
      const { data } = result;
      if (data && data.jobId !== entry.jobId && !isIndexing(data)) {
        // 같은 글의 최근 Job이 이미 다른 Job으로 끝나 있다(다른 사람의 재발행 등). 이 항목은 따라갈 대상이 없어 알림 없이 뺀다
        takeWatch(entry.postId);
        return;
      }
      if (data && data.jobId === entry.jobId && !isIndexing(data)) {
        const taken = takeWatch(entry.postId);
        if (taken?.notify) {
          announceIndexingResult(taken, data.state === 'SUCCESS' ? 'SUCCESS' : 'FAILED');
        }
      }
    });
  });
}
