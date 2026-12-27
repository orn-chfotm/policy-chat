import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, render } from '@testing-library/react';
import { AxiosError, type AxiosResponse } from 'axios';
import { StrictMode } from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { recordNotices } from '@/shared/lib/notify.testing';
import { fetchIndexingJob } from '../api/job.api';
import { registerWatch, type WatchEntry } from '../lib/indexingWatchStore';
import type { IndexingJob } from '../types/job.types';
import { IndexingWatcherView } from './IndexingWatcher.view';

vi.mock('../api/job.api', () => ({ fetchIndexingJob: vi.fn(), retryIndexingJob: vi.fn() }));
const fetchJob = vi.mocked(fetchIndexingJob);

const STORAGE_KEY = 'policy-chat:indexing-watch';
const entry = (rest: Partial<WatchEntry> = {}): WatchEntry => ({
  postId: 1, jobId: 7, boardName: '인사', title: '휴가 규정', notify: true, ...rest,
});
const job = (state: IndexingJob['state'], rest: Partial<IndexingJob> = {}): IndexingJob => ({
  jobId: 7, postId: 1, state, attempt: 1, total: 10, processed: 0, error: null, ...rest,
});
let log: ReturnType<typeof recordNotices>;
const notices = () => log.all().map(({ message, kind }) => ({ message, kind }));
const stored = () => JSON.parse(sessionStorage.getItem(STORAGE_KEY) ?? '[]') as WatchEntry[];
const wait = (ms: number) => act(async () => { await vi.advanceTimersByTimeAsync(ms); });

function mount(strict = false) {
  const client = new QueryClient();
  const tree = (
    <QueryClientProvider client={client}>
      <IndexingWatcherView />
    </QueryClientProvider>
  );
  return render(strict ? <StrictMode>{tree}</StrictMode> : tree);
}

beforeEach(() => {
  vi.useFakeTimers();
  fetchJob.mockReset();
  sessionStorage.clear();
  log = recordNotices();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
});
afterEach(() => {
  log.stop();
  vi.useRealTimers();
});

it('다른 화면에 있어도 끝난 Job의 게시판과 글 제목을 담아 한 번 알린다', async () => {
  registerWatch(entry());
  // 캐시에 값이 없으면 마운트 때 한 번 묻고, 이후 2.5초마다 묻는다
  fetchJob.mockResolvedValueOnce(job('RUNNING')).mockResolvedValueOnce(job('RUNNING')).mockResolvedValue(job('SUCCESS'));
  mount();
  await wait(2500);
  expect(notices()).toEqual([]);
  await wait(2600);
  expect(notices()).toEqual([{ message: "[인사] '휴가 규정' 글이 발행되었습니다.", kind: 'info' }]);
  expect(stored()).toEqual([]);
  await wait(10_000);
  expect(fetchJob).toHaveBeenCalledTimes(3);
  expect(notices()).toHaveLength(1);
});

it('FAILED면 오류 원문 없이 실패 알림을 error로 한 번 띄운다', async () => {
  registerWatch(entry());
  fetchJob.mockResolvedValue(job('FAILED', { error: '임베딩 모델에 연결하지 못했습니다.' }));
  mount();
  await wait(2600);
  expect(notices()).toEqual([{ message: "[인사] '휴가 규정' 글을 발행하지 못했습니다.", kind: 'error' }]);
  await wait(10_000);
  expect(notices()).toHaveLength(1);
});

it('sessionStorage에 남은 감시 목록을 새로고침 뒤 복원해 이어 확인한다', async () => {
  sessionStorage.setItem(STORAGE_KEY, JSON.stringify([entry()]));
  fetchJob.mockResolvedValue(job('SUCCESS'));
  mount();
  await wait(2600);
  expect(fetchJob).toHaveBeenCalledWith(7);
  expect(notices().map(({ message }) => message)).toEqual(["[인사] '휴가 규정' 글이 발행되었습니다."]);
});

it('이미 알린 Job은 다시 마운트하거나 복원해도 알리지 않는다', async () => {
  registerWatch(entry());
  fetchJob.mockResolvedValue(job('SUCCESS'));
  const first = mount(true);
  await wait(2600);
  expect(notices()).toHaveLength(1);
  first.unmount();
  mount(true);
  await wait(10_000);
  expect(notices()).toHaveLength(1);
  expect(fetchJob).toHaveBeenCalledTimes(1);
});

it('등록하지 않은 Job(다른 탭이나 다른 사람이 시작)은 확인도 알림도 하지 않는다', async () => {
  mount();
  await wait(10_000);
  expect(fetchJob).not.toHaveBeenCalled();
  expect(notices()).toEqual([]);
});

it('notify가 false인 항목은 끝나도 알리지 않고 목록에서만 뺀다', async () => {
  registerWatch(entry({ notify: false }));
  fetchJob.mockResolvedValue(job('SUCCESS'));
  mount();
  await wait(2600);
  expect(notices()).toEqual([]);
  expect(stored()).toEqual([]);
});

it('확인이 실패하면 알림 없이 계속 재시도하고 복구되면 알린다', async () => {
  registerWatch(entry());
  fetchJob.mockRejectedValue(new AxiosError('Network Error', 'ERR_NETWORK'));
  mount();
  await wait(12_500);
  expect(fetchJob.mock.calls.length).toBeGreaterThanOrEqual(3);
  expect(notices()).toEqual([]);
  expect(stored()).toHaveLength(1);
  fetchJob.mockResolvedValue(job('SUCCESS'));
  await wait(2600);
  expect(notices()).toHaveLength(1);
});

it('Job이 없으면(404) 알림 없이 목록에서 조용히 뺀다', async () => {
  registerWatch(entry());
  fetchJob.mockRejectedValue(new AxiosError('', '', undefined, undefined, { status: 404 } as AxiosResponse));
  mount();
  await wait(2600);
  expect(notices()).toEqual([]);
  expect(stored()).toEqual([]);
  await wait(10_000);
  expect(fetchJob).toHaveBeenCalledTimes(1);
});

it('실패를 알린 뒤 같은 jobId를 다시 등록하면(재시도) 성공도 알린다', async () => {
  registerWatch(entry());
  fetchJob.mockResolvedValue(job('FAILED'));
  mount();
  await wait(2600);
  expect(notices().map(({ kind }) => kind)).toEqual(['error']);

  fetchJob.mockResolvedValue(job('SUCCESS', { attempt: 1 }));
  act(() => {
    registerWatch(entry());
  });
  await wait(2600);
  expect(notices().map(({ kind }) => kind)).toEqual(['error', 'info']);
});

it('저장된 값이 깨져 있으면 빈 목록으로 본다', async () => {
  sessionStorage.setItem(STORAGE_KEY, '{깨짐');
  mount();
  await wait(5000);
  expect(fetchJob).not.toHaveBeenCalled();
});

it('404를 받은 글만 조용히 빼고 다른 글의 감시는 계속한다(지운 글의 Job)', async () => {
  registerWatch(entry({ postId: 1, jobId: 7 }));
  registerWatch(entry({ postId: 2, jobId: 8, title: '복무 규정' }));
  fetchJob.mockImplementation(async (jobId) => {
    if (jobId === 7) {
      throw new AxiosError('', '', undefined, undefined, {
        data: { code: 'JOB_NOT_FOUND', message: '없음', details: [] }, status: 404,
      } as AxiosResponse);
    }
    return job('SUCCESS', { jobId: 8, postId: 2 });
  });
  mount();
  await wait(2600);
  expect(stored()).toEqual([]);
  expect(notices()).toEqual([{ message: "[인사] '복무 규정' 글이 발행되었습니다.", kind: 'info' }]);
});

it('R10-1: 캐시의 Job이 끝났고 jobId가 항목과 다르면 항목을 알림 없이 뺀다', async () => {
  // X(7) 항목이 남은 채, 같은 글의 최근 Job이 Y(9)로 이미 끝나 있다
  registerWatch(entry({ postId: 1, jobId: 7 }));
  fetchJob.mockResolvedValue(job('SUCCESS', { jobId: 9 }));
  mount();
  await wait(2600);
  expect(stored()).toEqual([]);
  expect(notices()).toEqual([]);
  await wait(10_000);
  expect(fetchJob).toHaveBeenCalledTimes(1);
});

it('R10-1: 캐시의 Job이 아직 진행 중이면 항목을 빼지 않는다', async () => {
  registerWatch(entry({ postId: 1, jobId: 7 }));
  fetchJob.mockResolvedValue(job('RUNNING', { jobId: 9 }));
  mount();
  await wait(2600);
  expect(stored()).toHaveLength(1);
  expect(notices()).toEqual([]);
});
