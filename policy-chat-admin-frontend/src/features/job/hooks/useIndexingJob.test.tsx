import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, render, renderHook } from '@testing-library/react';
import type { ReactNode } from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { recordNotices } from '@/shared/lib/notify.testing';
import { fetchIndexingJob, retryIndexingJob } from '../api/job.api';
import { IndexingWatcherView } from '../components/IndexingWatcher.view';
import type { IndexingJob } from '../types/job.types';
import { useIndexingJob } from './useIndexingJob';

const refresh = vi.hoisted(() => vi.fn());
vi.mock('next/navigation', () => ({ useRouter: () => ({ refresh }) }));
vi.mock('../api/job.api', () => ({ fetchIndexingJob: vi.fn(), retryIndexingJob: vi.fn() }));
const fetchJob = vi.mocked(fetchIndexingJob);
const retryJob = vi.mocked(retryIndexingJob);

const LABELS = { boardName: '인사', title: '휴가 규정' };
const PUBLISHED = "[인사] '휴가 규정' 글이 발행되었습니다.";
const job = (state: IndexingJob['state'], jobId = 7): IndexingJob => ({
  jobId, postId: 1, state, attempt: 1, total: 10, processed: 0, error: null,
});
let log: ReturnType<typeof recordNotices>;
const messages = () => log.messages();
const wait = (ms: number) => act(async () => { await vi.advanceTimersByTimeAsync(ms); });

/** 글 화면의 훅과 레이아웃의 감시기를 같은 QueryClient에 함께 둔다. */
function setup(initial: IndexingJob | null) {
  const client = new QueryClient();
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>
      <IndexingWatcherView />
      {children}
    </QueryClientProvider>
  );
  return renderHook(() => useIndexingJob(1, initial, LABELS), { wrapper });
}

beforeEach(() => {
  vi.useFakeTimers();
  fetchJob.mockReset();
  retryJob.mockReset();
  refresh.mockReset();
  sessionStorage.clear();
  log = recordNotices();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
});

afterEach(() => {
  log.stop();
  vi.useRealTimers();
});

it('다른 탭이 시작해 진행 중이던 Job은 글 화면을 갱신하지만 알리지는 않고 한 번만 조회한다', async () => {
  fetchJob.mockResolvedValue(job('SUCCESS'));
  const { rerender } = setup(job('RUNNING'));
  await wait(2600);
  expect(refresh).toHaveBeenCalledTimes(1);
  expect(messages()).toEqual([]);
  rerender();
  await wait(10_000);
  expect(fetchJob).toHaveBeenCalledTimes(1);
});

it('진행 중이던 Job이 FAILED가 되면 글 화면을 다시 그린다', async () => {
  fetchJob.mockResolvedValue({ ...job('FAILED'), error: '실패' });
  const { result } = setup(job('RUNNING'));
  await wait(2600);
  expect(result.current.job?.state).toBe('FAILED');
  expect(refresh).toHaveBeenCalledTimes(1);
  expect(messages()).toEqual([]);
});

it('처음부터 SUCCESS인 Job은 조회도 알림도 없다', async () => {
  setup(job('SUCCESS'));
  await wait(6000);
  expect(fetchJob).not.toHaveBeenCalled();
  expect(messages()).toEqual([]);
});

it('발행 응답의 Job은 글 화면이 사라져도 감시기가 SUCCESS를 한 번 알린다', async () => {
  fetchJob.mockResolvedValue(job('SUCCESS'));
  const client = new QueryClient();
  const provide = (children: ReactNode) => <QueryClientProvider client={client}>{children}</QueryClientProvider>;
  // 감시기는 레이아웃에 있고, 글 화면은 따로 사라진다
  render(provide(<IndexingWatcherView />));
  const screen = renderHook(() => useIndexingJob(1, null, LABELS), { wrapper: ({ children }) => provide(children) });
  act(() => {
    screen.result.current.onStarted(job('QUEUED'));
  });
  screen.unmount();
  await wait(2600);
  expect(messages()).toEqual([PUBLISHED]);
  expect(fetchJob).toHaveBeenCalledTimes(1);
});

it('글 화면에 머무는 동안 시작한 Job이 끝나면 알림 한 번과 refresh를 하고 이중 조회를 하지 않는다', async () => {
  fetchJob.mockResolvedValueOnce(job('RUNNING')).mockResolvedValue(job('SUCCESS'));
  const { result } = setup(null);
  act(() => {
    result.current.onStarted(job('QUEUED'));
  });
  await wait(2500);
  await wait(2600);
  expect(messages()).toEqual([PUBLISHED]);
  expect(refresh).toHaveBeenCalledTimes(1);
  await wait(10_000);
  expect(fetchJob).toHaveBeenCalledTimes(2);
  expect(messages()).toEqual([PUBLISHED]);
});

it('onStarted로 이미 SUCCESS인 Job을 받으면 조회 없이 바로 알리고 refresh한다', async () => {
  const { result } = setup(null);
  act(() => {
    result.current.onStarted(job('SUCCESS'));
  });
  await wait(10_000);
  expect(messages()).toEqual([PUBLISHED]);
  expect(refresh).toHaveBeenCalledTimes(1);
  expect(fetchJob).not.toHaveBeenCalled();
});

it('onStarted로 이미 FAILED인 Job을 받으면 조회 없이 실패를 error로 알린다', async () => {
  const { result } = setup(null);
  act(() => {
    result.current.onStarted(job('FAILED'));
  });
  await wait(10_000);
  expect(log.all().map(({ message, kind }) => ({ message, kind }))).toEqual([
    { message: "[인사] '휴가 규정' 글을 발행하지 못했습니다.", kind: 'error' },
  ]);
  expect(fetchJob).not.toHaveBeenCalled();
});

it('재시도 응답이 진행 중이면 이어 확인해 SUCCESS를 알린다', async () => {
  retryJob.mockResolvedValue(job('QUEUED'));
  fetchJob.mockResolvedValue(job('SUCCESS'));
  const { result } = setup(job('FAILED'));
  await act(async () => {
    await result.current.onRetry(7);
  });
  await wait(2600);
  expect(messages()).toEqual([PUBLISHED]);
  expect(refresh).toHaveBeenCalled();
});

it('재시도 응답이 이미 SUCCESS면 바로 한 번만 알린다', async () => {
  retryJob.mockResolvedValue(job('SUCCESS'));
  const { result } = setup(job('FAILED'));
  await act(async () => {
    await result.current.onRetry(7);
  });
  await wait(6000);
  expect(messages()).toEqual([PUBLISHED]);
  expect(fetchJob).not.toHaveBeenCalled();
});
