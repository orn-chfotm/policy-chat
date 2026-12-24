import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, type AxiosResponse } from 'axios';
import { beforeEach, expect, it, vi } from 'vitest';
import { saveChunkTree } from '@/features/chunk/api/chunk.api';
import type { ChunkNode, ChunkTree } from '@/features/chunk/types/chunk.types';
import { approvePost, renamePost } from '@/features/post/api/post.api';
import type { Post } from '@/features/post/types/post.types';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { NoticesView } from '@/shared/ui/Notices.view';
import { PostEditorView } from './PostEditor.view';

const refresh = vi.hoisted(() => vi.fn());
vi.mock('next/navigation', () => ({ useRouter: () => ({ refresh }) }));
vi.mock('@/features/chunk/api/chunk.api', () => ({ saveChunkTree: vi.fn() }));
vi.mock('@/features/post/api/post.api', () => ({ approvePost: vi.fn(), renamePost: vi.fn() }));
vi.mock('@/features/job/api/job.api', () => ({ fetchParseJobs: vi.fn(async () => []), retryParseJob: vi.fn() }));
const save = vi.mocked(saveChunkTree);
const approve = vi.mocked(approvePost);
const rename = vi.mocked(renamePost);

const OPENED_AT = '2026-12-24T00:00:00Z';
const LATER_AT = '2026-12-24T00:00:30Z';
const SAVED_AT = '2026-12-24T00:01:00Z';

const node = (id: number, title: string, content: string): ChunkNode => ({
  key: String(id), id, parentKey: null, type: 'CONTENT', title, content, clauseNo: '', effectiveFrom: '', effectiveTo: '', sources: [],
});
const serverTree: ChunkTree = {
  updatedAt: OPENED_AT, chunks: [node(1, '목적', '첫 본문'), node(2, '범위', '둘째 본문')], relations: [],
};
const post: Post = {
  id: 7, boardId: 1, sourcePostId: null, title: '휴가 규정', status: 'DRAFT',
  approvedAt: null, publishedAt: null, createdAt: OPENED_AT, updatedAt: OPENED_AT,
};

const client = new QueryClient();
function Page({ tree = serverTree, current = post }: { tree?: ChunkTree; current?: Post }) {
  return (
    <QueryClientProvider client={client}>
      <NoticesView />
      <PostEditorView boardName="인사" post={current} files={[]} serverTree={tree} initialJobs={[]} />
    </QueryClientProvider>
  );
}

const content = (number: number) => screen.getByLabelText<HTMLTextAreaElement>(`CHUNK-00${number} 본문`);
const approveButton = () => screen.getByRole<HTMLButtonElement>('button', { name: '승인' });
const confirmApprove = async (user: ReturnType<typeof userEvent.setup>) =>
  user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: '승인' }));

const conflict = (message: string) => new AxiosError('', '', undefined, undefined, {
  data: { code: 'POST_EDIT_CONFLICT', message, details: [] }, status: 409,
} as AxiosResponse);

beforeEach(() => {
  refresh.mockReset();
  approve.mockReset();
  rename.mockReset();
  save.mockReset();
  save.mockImplementation(async (_postId, tree) => ({ ...tree, updatedAt: SAVED_AT }));
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
  vi.spyOn(document, 'hasFocus').mockReturnValue(true);
});

it('승인은 편집기가 마지막으로 받은 수정 시각을 보낸다', async () => {
  const user = userEvent.setup();
  render(<Page />);
  await user.type(content(1), '!');
  expect(approveButton().disabled).toBe(true);
  await user.click(screen.getByRole('button', { name: '저장' }));
  await waitFor(() => expect(approveButton().disabled).toBe(false));
  await user.click(approveButton());
  await confirmApprove(user);
  expect(approve).toHaveBeenCalledWith(7, SAVED_AT);
});

it('확인 대화상자가 열린 동안 새 내용이 들어와도 열 때의 수정 시각을 보낸다', async () => {
  const user = userEvent.setup();
  const { rerender } = render(<Page />);
  await user.click(approveButton());
  await screen.findByRole('alertdialog');
  rerender(<Page tree={{ ...serverTree, updatedAt: LATER_AT, chunks: [...serverTree.chunks, node(3, '추가', '셋째')] }} />);
  await confirmApprove(user);
  expect(approve).toHaveBeenCalledWith(7, OPENED_AT);
});

it('충돌 안내가 떠 있으면 승인할 수 없다', async () => {
  const user = userEvent.setup();
  save.mockRejectedValueOnce(conflict('충돌'));
  render(<Page />);
  await user.click(screen.getByRole('button', { name: 'CHUNK-001 삭제' }));
  await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: '삭제' }));
  expect(await screen.findByText(/다른 곳에서 먼저 수정/)).toBeTruthy();
  await waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
  expect(approveButton().disabled).toBe(true);
});

it('승인이 충돌하면 알리고 작성 중인 상태로 남는다', async () => {
  const user = userEvent.setup();
  approve.mockRejectedValueOnce(conflict('그 사이 글이 바뀌었습니다.'));
  render(<Page />);
  await user.click(approveButton());
  await confirmApprove(user);
  expect((await screen.findByRole('alert')).textContent).toContain('그 사이 글이 바뀌었습니다.');
  expect(screen.queryByText('게시글을 승인했습니다.')).toBeNull();
  expect(refresh).not.toHaveBeenCalled();
  expect(approveButton().disabled).toBe(false);
});

it('제목 저장을 기다리는 동안 입력한 청크 내용을 지우지 않고 다음 저장에 새 수정 시각을 쓴다', async () => {
  const user = userEvent.setup();
  let respond: (renamed: Post) => void = () => {};
  rename.mockReturnValueOnce(new Promise<Post>((resolve) => { respond = resolve; }));
  const { rerender } = render(<Page />);

  await user.click(screen.getByRole('button', { name: '제목 수정' }));
  await user.clear(screen.getByLabelText('게시글 제목'));
  await user.type(screen.getByLabelText('게시글 제목'), '연차 규정');
  await user.click(within(screen.getByLabelText('게시글 제목').closest('form')!).getByRole('button', { name: '저장' }));
  expect(rename).toHaveBeenCalledWith(7, '연차 규정', OPENED_AT);
  await user.type(content(1), '!');

  const renamed: Post = { ...post, title: '연차 규정', updatedAt: LATER_AT };
  respond(renamed);
  await waitFor(() => expect(screen.queryByLabelText('게시글 제목')).toBeNull());
  expect(refresh).toHaveBeenCalledTimes(1);
  expect(content(1).value).toBe('첫 본문!');

  // router.refresh()가 가져온 서버의 내용
  rerender(<Page current={renamed} tree={{ ...serverTree, updatedAt: LATER_AT }} />);
  expect(screen.getByRole('heading', { name: '에디터 검수: 연차 규정' })).toBeTruthy();
  expect(content(1).value).toBe('첫 본문!');
  expect(screen.queryByText(/다른 곳에서 먼저 수정/)).toBeNull();

  await user.click(screen.getByRole('button', { name: '저장' }));
  await waitFor(() => expect(save).toHaveBeenCalledTimes(1));
  expect(save.mock.calls[0]![1]).toMatchObject({ updatedAt: LATER_AT, chunks: [{ content: '첫 본문!' }, {}] });
});
