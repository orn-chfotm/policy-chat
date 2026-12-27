import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { copyPost } from '../api/post.api';
import { PostCopyButtonView } from './PostCopyButton.view';

const router = vi.hoisted(() => ({ refresh: vi.fn(), replace: vi.fn(), push: vi.fn() }));
vi.mock('next/navigation', () => ({ useRouter: () => router }));
vi.mock('../api/post.api', () => ({ copyPost: vi.fn() }));
const copy = vi.mocked(copyPost);

beforeEach(() => {
  copy.mockReset();
  router.push.mockReset();
});

it('누르면 요청 전에 제목과 설명이 든 확인창을 먼저 띄운다', async () => {
  const user = userEvent.setup();
  render(<PostCopyButtonView postId={7} title="휴가 규정" />);
  await user.click(screen.getByRole('button', { name: '휴가 규정 복제' }));
  const dialog = await screen.findByRole('alertdialog');
  expect(within(dialog).getByText("'휴가 규정' 글을 새 게시글로 복제할까요?")).toBeTruthy();
  expect(within(dialog).getByText(
    '제목, 파일, 청크를 그대로 가진 작성 중 글을 만들고 편집 화면으로 이동합니다. 원본 글은 바뀌지 않습니다.',
  )).toBeTruthy();
  expect(within(dialog).getByRole('button', { name: '복제' })).toBeTruthy();
  expect(copy).not.toHaveBeenCalled();
});

it('취소하면 요청하지 않는다', async () => {
  const user = userEvent.setup();
  render(<PostCopyButtonView postId={7} title="휴가 규정" />);
  await user.click(screen.getByRole('button', { name: '휴가 규정 복제' }));
  await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: '취소' }));
  await waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
  expect(copy).not.toHaveBeenCalled();
  expect(router.push).not.toHaveBeenCalled();
});

it('확인하면 복제하고 새 글의 편집 화면으로 이동한다', async () => {
  copy.mockResolvedValueOnce(42);
  const user = userEvent.setup();
  render(<PostCopyButtonView postId={7} title="휴가 규정" />);
  await user.click(screen.getByRole('button', { name: '휴가 규정 복제' }));
  await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: '복제' }));
  await waitFor(() => expect(router.push).toHaveBeenCalledWith('/posts/42'));
  expect(copy).toHaveBeenCalledTimes(1);
  expect(copy).toHaveBeenCalledWith(7);
});

it('요청 중 연속 클릭해도 한 번만 복제한다', async () => {
  let finish: (id: number) => void = () => undefined;
  copy.mockReturnValueOnce(new Promise<number>((resolve) => { finish = resolve; }));
  const user = userEvent.setup();
  render(<PostCopyButtonView postId={7} title="휴가 규정" />);
  await user.click(screen.getByRole('button', { name: '휴가 규정 복제' }));
  const button = within(await screen.findByRole('alertdialog')).getByRole('button', { name: '복제' });
  await user.click(button);
  await user.click(button);
  expect(copy).toHaveBeenCalledTimes(1);
  finish(5);
  await waitFor(() => expect(router.push).toHaveBeenCalledWith('/posts/5'));
});
