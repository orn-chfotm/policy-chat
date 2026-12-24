import { expect, it, vi } from 'vitest';
import { client } from '@/shared/api/client';
import { approvePost } from './post.api';

vi.mock('@/shared/api/client', () => ({ client: { post: vi.fn() } }));

it('승인 요청 본문에 수정 시각을 담는다', async () => {
  const post = vi.mocked(client.post).mockResolvedValue({ data: { data: {} } });
  await approvePost(7, '2026-12-24T00:00:00Z');
  expect(post).toHaveBeenCalledWith('/posts/7/approve', { updatedAt: '2026-12-24T00:00:00Z' });
});
