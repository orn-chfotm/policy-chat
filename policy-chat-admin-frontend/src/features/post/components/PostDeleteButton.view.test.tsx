import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, type AxiosResponse } from 'axios';
import { beforeEach, expect, it, vi } from 'vitest';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { deletePost } from '../api/post.api';
import { PostDeleteButtonView } from './PostDeleteButton.view';

const router = vi.hoisted(() => ({ refresh: vi.fn(), replace: vi.fn(), push: vi.fn() }));
vi.mock('next/navigation', () => ({ useRouter: () => router }));
vi.mock('../api/post.api', () => ({ deletePost: vi.fn() }));
const remove = vi.mocked(deletePost);

const post = { id: 7, boardId: 3, title: '휴가 규정', status: 'DRAFT' } as const;
const notices = () => noticeStore.get().map(({ message, kind }) => ({ message, kind }));
const fail = (status: number, code: string, message: string) => new AxiosError('', '', undefined, undefined, {
  data: { code, message, details: [] }, status,
} as AxiosResponse);
const open = async (user: ReturnType<typeof userEvent.setup>) =>
  user.click(screen.getByRole('button', { name: '휴가 규정 삭제' }));
const confirm = async (user: ReturnType<typeof userEvent.setup>) =>
  user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: '삭제' }));

beforeEach(() => {
  remove.mockReset();
  router.refresh.mockReset();
  router.replace.mockReset();
  router.push.mockReset();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
});

it('누르면 요청 전에 제목이 든 확인창을 먼저 띄운다', async () => {
  const user = userEvent.setup();
  render(<PostDeleteButtonView post={post} />);
  await open(user);
  const dialog = await screen.findByRole('alertdialog');
  expect(within(dialog).getByText("'휴가 규정' 글을 삭제할까요?")).toBeTruthy();
  expect(within(dialog).getByText('청크, 파일, 발행 기록을 모두 지우며 되돌릴 수 없습니다.')).toBeTruthy();
  expect(remove).not.toHaveBeenCalled();
});

it('과거 글(ARCHIVED)이면 다시 발행할 수 없다는 문구를 덧붙인다', async () => {
  const user = userEvent.setup();
  render(<PostDeleteButtonView post={{ ...post, status: 'ARCHIVED' }} />);
  await open(user);
  const dialog = await screen.findByRole('alertdialog');
  expect(dialog.textContent).toContain('청크, 파일, 발행 기록을 모두 지우며 되돌릴 수 없습니다.');
  expect(dialog.textContent).toContain('이 글로 다시 발행할 수 없게 됩니다.');
});

it('다른 상태에는 다시 발행 문구가 없다', async () => {
  const user = userEvent.setup();
  render(<PostDeleteButtonView post={{ ...post, status: 'APPROVED' }} />);
  await open(user);
  expect((await screen.findByRole('alertdialog')).textContent).not.toContain('다시 발행할 수 없게');
});

it('취소하면 요청하지 않고 확인창이 닫힌다', async () => {
  const user = userEvent.setup();
  render(<PostDeleteButtonView post={post} />);
  await open(user);
  await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: '취소' }));
  await waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
  expect(remove).not.toHaveBeenCalled();
  expect(router.refresh).not.toHaveBeenCalled();
});

it('확인 버튼은 위험 표시(destructive)다', async () => {
  const user = userEvent.setup();
  render(<PostDeleteButtonView post={post} />);
  await open(user);
  const button = within(await screen.findByRole('alertdialog')).getByRole('button', { name: '삭제' });
  expect(button.className).toContain('bg-destructive');
});

it('목록에서 지우면 성공 알림을 띄우고 목록을 다시 그린다(이동하지 않는다)', async () => {
  remove.mockResolvedValueOnce();
  const user = userEvent.setup();
  render(<PostDeleteButtonView post={post} />);
  await open(user);
  await confirm(user);
  await waitFor(() => expect(router.refresh).toHaveBeenCalledTimes(1));
  expect(remove).toHaveBeenCalledWith(7);
  expect(notices()).toEqual([{ message: "'휴가 규정' 글을 삭제했습니다.", kind: 'info' }]);
  expect(router.replace).not.toHaveBeenCalled();
  expect(router.push).not.toHaveBeenCalled();
});

it('편집 화면에서 지우면 그 글의 게시판 목록으로 replace 이동한다', async () => {
  remove.mockResolvedValueOnce();
  const user = userEvent.setup();
  render(<PostDeleteButtonView post={post} leaveToBoard />);
  await open(user);
  await confirm(user);
  await waitFor(() => expect(router.replace).toHaveBeenCalledWith('/boards/3'));
  expect(router.push).not.toHaveBeenCalled();
  expect(notices()).toEqual([{ message: "'휴가 규정' 글을 삭제했습니다.", kind: 'info' }]);
});

it.each([
  [404, 'POST_DELETE_FAILED', '이미 삭제된 게시글입니다.'],
  [409, 'POST_PUBLISHED_NOT_DELETABLE', '발행 중인 글은 삭제할 수 없습니다.'],
  [409, 'POST_INDEXING_IN_PROGRESS', '색인이 진행 중인 글은 삭제할 수 없습니다.'],
  [409, 'POST_PARSING_IN_PROGRESS', '텍스트 추출이 진행 중인 글은 삭제할 수 없습니다.'],
])('%i %s는 응답 message를 오류 알림으로 보이고 성공 처리를 하지 않는다', async (status, code, message) => {
  remove.mockRejectedValueOnce(fail(status, code, message));
  const user = userEvent.setup();
  render(<PostDeleteButtonView post={post} leaveToBoard />);
  await open(user);
  await confirm(user);
  await waitFor(() => expect(notices()).toEqual([{ message, kind: 'error' }]));
  expect(router.refresh).not.toHaveBeenCalled();
  expect(router.replace).not.toHaveBeenCalled();
  await waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
  expect(screen.getByRole<HTMLButtonElement>('button', { name: '휴가 규정 삭제' }).disabled).toBe(false);
});

it('요청 중에는 확인창 버튼이 비활성이고 연속 클릭해도 한 번만 요청한다', async () => {
  let finish: () => void = () => undefined;
  remove.mockReturnValueOnce(new Promise<void>((resolve) => { finish = resolve; }));
  const user = userEvent.setup();
  render(<PostDeleteButtonView post={post} />);
  await open(user);
  const button = within(await screen.findByRole('alertdialog')).getByRole('button', { name: '삭제' });
  await user.click(button);
  await user.click(button);
  await waitFor(() => expect((button as HTMLButtonElement).disabled).toBe(true));
  expect(remove).toHaveBeenCalledTimes(1);
  finish();
  await waitFor(() => expect(router.refresh).toHaveBeenCalledTimes(1));
});

it('발행 중인 글은 버튼이 비활성이고 안내가 있으며 눌러도 확인창이 뜨지 않는다', async () => {
  const user = userEvent.setup();
  render(<PostDeleteButtonView post={{ ...post, status: 'PUBLISHED' }} />);
  const button = screen.getByRole('button', { name: /휴가 규정 삭제/ });
  expect(button.getAttribute('aria-disabled')).toBe('true');
  expect(button.getAttribute('title')).toBe('발행 중인 글은 삭제할 수 없습니다');
  expect(button.getAttribute('aria-describedby')).toBeTruthy();
  await user.click(button);
  expect(screen.queryByRole('alertdialog')).toBeNull();
  expect(remove).not.toHaveBeenCalled();
});

it('발행 중이 아닌 글의 버튼은 활성이다', () => {
  render(<PostDeleteButtonView post={{ ...post, status: 'APPROVED' }} />);
  const button = screen.getByRole('button', { name: '휴가 규정 삭제' });
  expect(button.getAttribute('aria-disabled')).toBeNull();
  expect((button as HTMLButtonElement).disabled).toBe(false);
});
