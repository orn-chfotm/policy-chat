import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, type AxiosResponse } from 'axios';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { fetchIndexingJob, retryIndexingJob } from '@/features/job/api/job.api';
import { IndexingWatcherView } from '@/features/job/components/IndexingWatcher.view';
import type { IndexingJob } from '@/features/job/types/job.types';
import { publishPost } from '@/features/post/api/post.api';
import type { Post, PostStatus } from '@/features/post/types/post.types';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { recordNotices } from '@/shared/lib/notify.testing';
import { NoticesView } from '@/shared/ui/Notices.view';
import { PostEditorView } from './PostEditor.view';

const refresh = vi.hoisted(() => vi.fn());
vi.mock('next/navigation', () => ({ useRouter: () => ({ refresh }) }));
vi.mock('@/features/chunk/api/chunk.api', () => ({ saveChunkTree: vi.fn() }));
vi.mock('@/features/post/api/post.api', () => ({ approvePost: vi.fn(), renamePost: vi.fn(), publishPost: vi.fn() }));
vi.mock('@/features/job/api/job.api', () => ({
  fetchParseJobs: vi.fn(async () => []), retryParseJob: vi.fn(), fetchIndexingJob: vi.fn(), retryIndexingJob: vi.fn(),
}));
const publish = vi.mocked(publishPost<IndexingJob>);
const fetchJob = vi.mocked(fetchIndexingJob);
const retry = vi.mocked(retryIndexingJob);

const OPENED_AT = '2026-12-24T00:00:00Z';
const post = (status: PostStatus): Post => ({
  id: 7, boardId: 1, sourcePostId: null, title: '휴가 규정', status,
  approvedAt: null, publishedAt: null, createdAt: OPENED_AT, updatedAt: OPENED_AT,
});
const job = (state: IndexingJob['state'], rest: Partial<IndexingJob> = {}): IndexingJob => ({
  jobId: 11, postId: 7, state, attempt: 1, total: 42, processed: 0, error: null, ...rest,
});

let client: QueryClient;
let log: ReturnType<typeof recordNotices>;
function Page({ status = 'APPROVED', initial = null }: { status?: PostStatus; initial?: IndexingJob | null }) {
  return (
    <QueryClientProvider client={client}>
      <NoticesView />
      <IndexingWatcherView />
      <PostEditorView
        boardName="인사" post={post(status)} files={[]} serverTree={{ updatedAt: OPENED_AT, chunks: [], relations: [] }}
        initialJobs={[]} initialIndexingJob={initial}
      />
    </QueryClientProvider>
  );
}

const button = (name: string) => screen.queryByRole<HTMLButtonElement>('button', { name });
const jobStatus = () => screen.queryByRole('status', { name: '발행 상태' });
const setup = () => userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
type User = ReturnType<typeof setup>;
const wait = (ms: number) => act(async () => { await vi.advanceTimersByTimeAsync(ms); });

async function clickPublish(user: User, answer: '발행' | '취소' = '발행') {
  await user.click(screen.getByRole('button', { name: '발행' }));
  await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: answer }));
  await waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
}

const rejected = (code: string, message: string) => new AxiosError('', '', undefined, undefined, {
  data: { code, message, details: [] }, status: 409,
} as AxiosResponse);

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  client = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } });
  refresh.mockReset();
  publish.mockReset();
  fetchJob.mockReset();
  retry.mockReset();
  sessionStorage.clear();
  log = recordNotices();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
});
afterEach(() => {
  log.stop();
  client.clear();
  vi.useRealTimers();
});

it('DRAFT 글에는 승인 버튼만 있다', () => {
  render(<Page status="DRAFT" />);
  expect(button('승인')).toBeTruthy();
  expect(button('발행')).toBeNull();
});

it.each<PostStatus>(['APPROVED', 'ARCHIVED'])('%s 글에는 발행 버튼이 있고 승인 버튼은 없다', (status) => {
  render(<Page status={status} />);
  expect(button('발행')).toBeTruthy();
  expect(button('승인')).toBeNull();
  expect(jobStatus()).toBeNull();
});

it('예전 발행 Job이 성공한 ARCHIVED 글에도 발행 버튼이 보이고 폴링과 refresh를 하지 않는다', async () => {
  render(<Page status="ARCHIVED" initial={job('SUCCESS', { processed: 42 })} />);
  expect(button('발행')).toBeTruthy();
  expect(jobStatus()).toBeNull();
  await wait(10_000);
  expect(fetchJob).not.toHaveBeenCalled();
  expect(refresh).not.toHaveBeenCalled();
});

it('PUBLISHED 글에는 승인과 발행 버튼이 없다', () => {
  render(<Page status="PUBLISHED" initial={job('SUCCESS')} />);
  expect(button('발행')).toBeNull();
  expect(button('승인')).toBeNull();
});

it.each([
  ['QUEUED', '발행 대기'],
  ['RUNNING', '색인 중'],
  ['VERIFYING', '색인 확인 중'],
] as const)('%s Job으로 화면을 열면 단계와 진행률을 보이고 발행 버튼은 없다', (state, label) => {
  render(<Page initial={job(state, { processed: 8 })} />);
  expect(jobStatus()?.textContent).toContain(label);
  expect(jobStatus()?.textContent).toContain('8 / 42');
  expect(button('발행')).toBeNull();
});

it('FAILED Job으로 화면을 열면 오류와 재시도 버튼만 보인다', async () => {
  render(<Page initial={job('FAILED', { error: '임베딩 모델에 연결하지 못했습니다.' })} />);
  expect(jobStatus()?.textContent).toContain('발행 실패');
  expect(jobStatus()?.textContent).toContain('임베딩 모델에 연결하지 못했습니다.');
  expect(button('발행 재시도')).toBeTruthy();
  expect(button('발행')).toBeNull();
  await wait(10_000);
  expect(fetchJob).not.toHaveBeenCalled();
  expect(refresh).not.toHaveBeenCalled();
});

it('확인 대화상자에서 취소하면 요청하지 않는다', async () => {
  const user = setup();
  render(<Page />);
  await clickPublish(user, '취소');
  expect(publish).not.toHaveBeenCalled();
});

it('발행 응답의 Job을 2.5초마다 조회하고 성공하면 멈춘 뒤 한 번만 다시 그린다', async () => {
  const user = setup();
  publish.mockResolvedValue(job('QUEUED'));
  fetchJob
    .mockResolvedValueOnce(job('RUNNING', { processed: 8 }))
    .mockResolvedValue(job('SUCCESS', { processed: 42 }));
  render(<Page />);
  await clickPublish(user);
  expect(publish).toHaveBeenCalledWith(7, expect.stringMatching(/^.{1,100}$/));
  await waitFor(() => expect(jobStatus()?.textContent).toContain('발행 대기'));
  expect(button('발행')).toBeNull();

  await wait(2500);
  expect(fetchJob).toHaveBeenCalledWith(11);
  expect(jobStatus()?.textContent).toContain('8 / 42');
  expect(refresh).not.toHaveBeenCalled();

  await wait(2500);
  await waitFor(() => expect(jobStatus()).toBeNull());
  expect(refresh).toHaveBeenCalledTimes(1);
  await wait(10_000);
  expect(fetchJob).toHaveBeenCalledTimes(2);
  expect(refresh).toHaveBeenCalledTimes(1);
  // 글 화면과 감시기가 같은 Job을 이중으로 조회하지 않고, 알림은 한 번이다
  expect(log.messages()).toEqual(["[인사] '휴가 규정' 글이 발행되었습니다."]);
});

it('진행 중에 실패하면 폴링을 멈추고 오류를 보인다', async () => {
  fetchJob.mockResolvedValue(job('FAILED', { error: '색인 건수가 다릅니다.' }));
  render(<Page initial={job('RUNNING')} />);
  await wait(2500);
  await waitFor(() => expect(jobStatus()?.textContent).toContain('색인 건수가 다릅니다.'));
  await wait(10_000);
  expect(fetchJob).toHaveBeenCalledTimes(1);
  expect(refresh).toHaveBeenCalledTimes(1);
  // 다른 탭이 시작한 Job은 알리지 않는다
  expect(screen.queryByText(/글을 발행하지 못했습니다/)).toBeNull();
});

it('이 탭에서 시작한 Job이 실패하면 오류 원문 없이 실패 알림을 띄운다', async () => {
  const user = setup();
  publish.mockResolvedValue(job('QUEUED'));
  fetchJob.mockResolvedValue(job('FAILED', { error: '색인 건수가 다릅니다.' }));
  render(<Page />);
  await clickPublish(user);
  await wait(2600);
  const alert = await screen.findByRole('alert');
  expect(alert.textContent).toContain("[인사] '휴가 규정' 글을 발행하지 못했습니다.");
  expect(alert.textContent).not.toContain('색인 건수가 다릅니다.');
  expect(refresh).toHaveBeenCalledTimes(1);
});

it('재시도하면 같은 Job의 폴링을 다시 시작한다', async () => {
  const user = setup();
  fetchJob.mockResolvedValueOnce(job('FAILED', { error: '실패' }));
  retry.mockResolvedValue(job('QUEUED', { attempt: 2 }));
  render(<Page initial={job('RUNNING')} />);
  await wait(2500);
  await user.click(await screen.findByRole('button', { name: '발행 재시도' }));
  expect(retry).toHaveBeenCalledWith(11);
  await waitFor(() => expect(jobStatus()?.textContent).toContain('발행 대기'));

  fetchJob.mockResolvedValue(job('SUCCESS', { attempt: 2, processed: 42 }));
  await wait(2500);
  await waitFor(() => expect(jobStatus()).toBeNull());
  expect(fetchJob).toHaveBeenCalledTimes(2);
  expect(refresh).toHaveBeenCalledTimes(2);
});

it('조회가 잠시 실패해도 마지막 상태를 유지하고 폴링을 이어간다', async () => {
  fetchJob.mockRejectedValue(new AxiosError('Network Error', 'ERR_NETWORK'));
  render(<Page initial={job('RUNNING', { processed: 8 })} />);
  await wait(20_000);
  expect(jobStatus()?.textContent).toContain('8 / 42');
  fetchJob.mockResolvedValue(job('RUNNING', { processed: 20 }));
  await wait(20_000);
  expect(jobStatus()?.textContent).toContain('20 / 42');
});

it('새 서버 값이 와도 진행 중인 Job 표시가 옛 값으로 돌아가지 않는다', async () => {
  const user = setup();
  publish.mockResolvedValue(job('RUNNING', { jobId: 12, processed: 3 }));
  const { rerender } = render(<Page status="ARCHIVED" initial={job('SUCCESS')} />);
  await clickPublish(user);
  await waitFor(() => expect(jobStatus()?.textContent).toContain('3 / 42'));
  rerender(<Page status="ARCHIVED" initial={job('SUCCESS')} />);
  expect(jobStatus()?.textContent).toContain('3 / 42');
  expect(refresh).not.toHaveBeenCalled();
});

it('발행 응답이 이미 끝난 Job이면 폴링 없이 글 상태를 다시 그린다', async () => {
  const user = setup();
  publish.mockResolvedValue(job('SUCCESS', { processed: 42 }));
  render(<Page />);
  await clickPublish(user);
  await waitFor(() => expect(refresh).toHaveBeenCalledTimes(1));
  await wait(10_000);
  expect(fetchJob).not.toHaveBeenCalled();
  expect(log.messages()).toEqual(["[인사] '휴가 규정' 글이 발행되었습니다."]);
});

it('응답을 받지 못한 뒤 다시 누르면 같은 키를 쓰고, 응답을 받은 뒤에는 새 키를 쓴다', async () => {
  const user = setup();
  publish
    .mockRejectedValueOnce(new AxiosError('Network Error', 'ERR_NETWORK'))
    .mockRejectedValueOnce(rejected('INDEXING_JOB_IN_PROGRESS', '같은 게시판에서 발행 중입니다.'))
    .mockResolvedValueOnce(job('SUCCESS'))
    .mockResolvedValueOnce(job('SUCCESS'));
  render(<Page />);
  for (let count = 1; count <= 4; count += 1) {
    await clickPublish(user);
    await waitFor(() => expect(button('발행')?.disabled).toBe(false));
    expect(publish).toHaveBeenCalledTimes(count);
  }
  const [first, second, third, fourth] = publish.mock.calls.map(([, key]) => key);
  expect(second).toBe(first);
  expect(third).not.toBe(second);
  expect(fourth).not.toBe(third);
});

it.each([
  ['INDEXING_JOB_IN_PROGRESS', '같은 게시판에서 발행 중입니다.'],
  ['POST_NOT_PUBLISHABLE', '승인된 글이나 과거 글만 발행할 수 있습니다.'],
])('발행이 %s이면 서버 문구를 알린다', async (code, message) => {
  const user = setup();
  publish.mockRejectedValue(rejected(code, message));
  render(<Page />);
  await clickPublish(user);
  expect((await screen.findByRole('alert')).textContent).toContain(message);
  expect(button('발행')).toBeTruthy();
});
