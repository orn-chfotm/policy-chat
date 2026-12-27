import { render, screen, within } from '@testing-library/react';
import { expect, it, vi } from 'vitest';
import type { Post, PostStatus } from '../types/post.types';
import { PostListView } from './PostList.view';

vi.mock('next/navigation', () => ({ useRouter: () => ({ refresh: vi.fn(), push: vi.fn(), replace: vi.fn() }) }));
vi.mock('../api/post.api', () => ({ copyPost: vi.fn(), deletePost: vi.fn() }));

const AT = '2026-12-24T00:00:00Z';
const post = (id: number, title: string, status: PostStatus): Post => ({
  id, boardId: 1, sourcePostId: null, title, status, approvedAt: null, publishedAt: null, createdAt: AT, updatedAt: AT,
});

it('모든 행에 삭제 버튼이 있고, 복제 버튼 바로 옆에 둔다', () => {
  render(<PostListView posts={[post(1, '가', 'APPROVED'), post(2, '나', 'PUBLISHED'), post(3, '다', 'DRAFT')]} emptyMessage="없음" />);
  const rows = screen.getAllByRole('listitem');
  expect(rows).toHaveLength(3);
  rows.forEach((row, index) => {
    const title = ['가', '나', '다'][index];
    expect(within(row).getByRole('button', { name: new RegExp(`${title} 삭제`) })).toBeTruthy();
    expect(within(row).getByRole('button', { name: `${title} 복제` })).toBeTruthy();
    const names = within(row).getAllByRole('button').map((button) => button.getAttribute('aria-label'));
    expect(names.indexOf(`${title} 삭제`) - names.indexOf(`${title} 복제`)).toBe(1);
  });
});

it('발행 중인 행의 삭제만 비활성이다', () => {
  render(<PostListView posts={[post(1, '가', 'APPROVED'), post(2, '나', 'PUBLISHED')]} emptyMessage="없음" />);
  const [first, second] = screen.getAllByRole('listitem') as [HTMLElement, HTMLElement];
  expect(within(first).getByRole('button', { name: '가 삭제' }).getAttribute('aria-disabled')).toBeNull();
  expect(within(second).getByRole('button', { name: /나 삭제/ }).getAttribute('aria-disabled')).toBe('true');
});
