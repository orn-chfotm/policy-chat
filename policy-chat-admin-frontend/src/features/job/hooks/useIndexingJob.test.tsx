import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, renderHook } from '@testing-library/react';
import type { ReactNode } from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { fetchIndexingJob, retryIndexingJob } from '../api/job.api';
import type { IndexingJob } from '../types/job.types';
import { useIndexingJob } from './useIndexingJob';

const refresh = vi.hoisted(() => vi.fn());
vi.mock('next/navigation', () => ({ useRouter: () => ({ refresh }) }));
vi.mock('../api/job.api', () => ({ fetchIndexingJob: vi.fn(), retryIndexingJob: vi.fn() }));
const fetchJob = vi.mocked(fetchIndexingJob);
const retryJob = vi.mocked(retryIndexingJob);

const job = (state: IndexingJob['state'], jobId = 7): IndexingJob => ({
  jobId, postId: 1, state, attempt: 1, total: 10, processed: 0, error: null,
});
const messages = () => noticeStore.get().map(({ message }) => message);

function setup(initial: IndexingJob | null) {
  const client = new QueryClient();
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
  return renderHook(() => useIndexingJob(1, initial), { wrapper });
}

beforeEach(() => {
  vi.useFakeTimers();
  fetchJob.mockReset();
  retryJob.mockReset();
  refresh.mockReset();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
});

afterEach(() => {
  vi.useRealTimers();
});

it('진행 중이던 Job이 SUCCESS가 되면 발행 알림을 한 번만 띄운다', async () => {
  fetchJob.mockResolvedValue(job('SUCCESS'));
  const { rerender } = setup(job('RUNNING'));
  await act(async () => {
    await vi.advanceTimersByTimeAsync(2600);
  });
  expect(messages()).toEqual(['발행되었습니다.']);
  expect(refresh).toHaveBeenCalled();
  rerender();
  await act(async () => {
    await vi.advanceTimersByTimeAsync(1000);
  });
  expect(fetchJob).toHaveBeenCalledTimes(1);
  expect(messages()).toEqual(['발행되었습니다.']);
});

it('처음부터 SUCCESS인 Job은 알림을 띄우지 않는다', async () => {
  setup(job('SUCCESS'));
  await act(async () => {
    await vi.advanceTimersByTimeAsync(6000);
  });
  expect(messages()).toEqual([]);
});

it('화면을 떠난 뒤 폴링 응답이 도착해도 알림을 띄우지 않는다', async () => {
  let resolve: (value: IndexingJob) => void = () => {};
  fetchJob.mockReturnValue(new Promise<IndexingJob>((r) => { resolve = r; }));
  const { unmount } = setup(job('RUNNING'));
  await act(async () => {
    await vi.advanceTimersByTimeAsync(2600);
  });
  unmount();
  await act(async () => {
    resolve(job('SUCCESS'));
    await vi.advanceTimersByTimeAsync(100);
  });
  expect(messages()).toEqual([]);
});

it('화면을 떠난 뒤 재시도 응답이 SUCCESS로 도착해도 알림을 띄우지 않는다', async () => {
  let resolve: (value: IndexingJob) => void = () => {};
  retryJob.mockReturnValue(new Promise<IndexingJob>((r) => { resolve = r; }));
  const { result, unmount } = setup(job('FAILED'));
  let pending: Promise<boolean> = Promise.resolve(false);
  act(() => {
    pending = result.current.onRetry(7);
  });
  unmount();
  await act(async () => {
    resolve(job('SUCCESS'));
    await pending;
  });
  expect(messages()).toEqual([]);
});

it('onStarted로 이미 SUCCESS인 Job을 받으면 알림을 한 번 띄운다', async () => {
  const { result } = setup(null);
  act(() => {
    result.current.onStarted(job('SUCCESS'));
  });
  await act(async () => {
    await vi.advanceTimersByTimeAsync(100);
  });
  expect(messages()).toEqual(['발행되었습니다.']);
});

it('진행 중 화면에서 onStarted로 SUCCESS를 받아도 같은 Job의 알림은 한 번이다', async () => {
  const { result } = setup(job('RUNNING'));
  act(() => {
    result.current.onStarted(job('SUCCESS'));
  });
  await act(async () => {
    await vi.advanceTimersByTimeAsync(100);
  });
  expect(messages()).toEqual(['발행되었습니다.']);
});
