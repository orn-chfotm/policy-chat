import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { beforeEach, expect, it, vi } from 'vitest';
import type { ChunkTree } from '@/features/chunk/types/chunk.types';
import { deletePost } from '@/features/post/api/post.api';
import type { Post, PostStatus } from '@/features/post/types/post.types';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { NoticesView } from '@/shared/ui/Notices.view';
import { PostEditorView } from './PostEditor.view';

const router = vi.hoisted(() => ({ refresh: vi.fn(), replace: vi.fn(), push: vi.fn() }));
vi.mock('next/navigation', () => ({ useRouter: () => router }));
vi.mock('@/features/chunk/api/chunk.api', () => ({ saveChunkTree: vi.fn() }));
vi.mock('@/features/post/api/post.api', () => ({ approvePost: vi.fn(), renamePost: vi.fn(), copyPost: vi.fn(), deletePost: vi.fn() }));
vi.mock('@/features/job/api/job.api', () => ({ fetchParseJobs: vi.fn(async () => []), retryParseJob: vi.fn() }));
const remove = vi.mocked(deletePost);

const AT = '2026-12-24T00:00:00Z';
const tree: ChunkTree = { updatedAt: AT, chunks: [], relations: [] };
const post = (status: PostStatus): Post => ({
  id: 7, boardId: 3, sourcePostId: null, title: '휴가 규정', status, approvedAt: null, publishedAt: null, createdAt: AT, updatedAt: AT,
});

function Page({ current }: { current: Post }) {
  return (
    <QueryClientProvider client={new QueryClient()}>
      <PostEditorView boardName="인사" post={current} files={[]} serverTree={tree} initialJobs={[]} initialIndexingJob={null} />
    </QueryClientProvider>
  );
}

beforeEach(() => {
  remove.mockReset();
  router.refresh.mockReset();
  router.replace.mockReset();
  router.push.mockReset();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
  vi.spyOn(document, 'hasFocus').mockReturnValue(true);
});

it('읽기 전용 글은 헤더에서 복제 버튼 바로 옆에 삭제 버튼이 있다', () => {
  render(<Page current={post('APPROVED')} />);
  const header = screen.getByRole('navigation', { name: '현재 위치' }).parentElement as HTMLElement;
  const names = within(header).getAllByRole('button').map((button) => button.getAttribute('aria-label'));
  expect(names.indexOf('휴가 규정 삭제') - names.indexOf('휴가 규정 복제')).toBe(1);
});

it('복제 버튼이 없는 DRAFT는 그 자리에 삭제 버튼만 있다', () => {
  render(<Page current={post('DRAFT')} />);
  const header = screen.getByRole('navigation', { name: '현재 위치' }).parentElement as HTMLElement;
  expect(within(header).getByRole('button', { name: '휴가 규정 삭제' })).toBeTruthy();
  expect(within(header).queryByRole('button', { name: '휴가 규정 복제' })).toBeNull();
});

it('발행 중인 글의 편집 화면 삭제 버튼은 비활성이다', () => {
  render(<Page current={post('PUBLISHED')} />);
  expect(screen.getByRole('button', { name: '휴가 규정 삭제' }).getAttribute('aria-disabled')).toBe('true');
});

it('편집 화면에서 지우면 게시판 목록으로 replace 이동하고, 화면이 사라져도 성공 알림이 남는다', async () => {
  remove.mockResolvedValueOnce();
  const user = userEvent.setup();
  // 알림은 레이아웃에 있어 글 화면과 따로 산다
  const shell = render(<NoticesView />);
  const editor = render(<Page current={post('DRAFT')} />);
  await user.click(screen.getByRole('button', { name: '휴가 규정 삭제' }));
  await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: '삭제' }));
  await waitFor(() => expect(router.replace).toHaveBeenCalledWith('/boards/3'));
  expect(router.push).not.toHaveBeenCalled();
  editor.unmount();
  expect(within(shell.container).getByText("'휴가 규정' 글을 삭제했습니다.")).toBeTruthy();
});

it('알림 컴포넌트는 페이지(children)가 아니라 루트 레이아웃에 있다', () => {
  const source = readFileSync(resolve(process.cwd(), 'src/app/layout.tsx'), 'utf8');
  const mainEnd = source.indexOf('</main>');
  expect(mainEnd).toBeGreaterThan(-1);
  expect(source.indexOf('<NoticesView />')).toBeGreaterThan(mainEnd);
});
