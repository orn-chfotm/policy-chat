import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, type AxiosResponse } from 'axios';
import { beforeEach, expect, it, vi } from 'vitest';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { renamePost } from '../api/post.api';
import type { Post } from '../types/post.types';
import { PostTitleView } from './PostTitle.view';

vi.mock('../api/post.api', () => ({ renamePost: vi.fn() }));
const rename = vi.mocked(renamePost);

const AT = '2026-12-24T00:00:00Z';
const post: Post = {
  id: 7, boardId: 1, sourcePostId: null, title: '휴가 규정', status: 'DRAFT',
  approvedAt: null, publishedAt: null, createdAt: AT, updatedAt: AT,
};

beforeEach(() => {
  rename.mockReset();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
});

it('수정할 게시글이 없어 404를 받으면 BE 문구를 오류 알림으로 보이고 입력창을 유지한다', async () => {
  const message = '수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다.';
  rename.mockRejectedValueOnce(new AxiosError('', '', undefined, undefined, {
    data: { code: 'POST_UPDATE_FAILED', message, details: [] }, status: 404,
  } as AxiosResponse));
  const onRenamed = vi.fn();
  const user = userEvent.setup();
  render(<PostTitleView post={post} updatedAt={AT} onRenamed={onRenamed} />);
  await user.click(screen.getByRole('button', { name: '제목 수정' }));
  await user.click(screen.getByRole('button', { name: '저장' }));
  await waitFor(() =>
    expect(noticeStore.get().map(({ message: text, kind }) => ({ text, kind }))).toEqual([{ text: message, kind: 'error' }]));
  expect(onRenamed).not.toHaveBeenCalled();
  expect(screen.getByLabelText<HTMLInputElement>('게시글 제목').value).toBe('휴가 규정');
});
