import { expect, it, vi } from 'vitest';
import { client } from '@/shared/api/client';
import { approvePost, publishPost } from './post.api';

vi.mock('@/shared/api/client', () => ({ client: { post: vi.fn() } }));

it('승인 요청 본문에 수정 시각을 담는다', async () => {
  const post = vi.mocked(client.post).mockResolvedValue({ data: { data: {} } });
  await approvePost(7, '2026-12-24T00:00:00Z');
  expect(post).toHaveBeenCalledWith('/posts/7/approve', { updatedAt: '2026-12-24T00:00:00Z' });
});

it('발행 요청은 Idempotency-Key 헤더를 담고 응답의 Job을 돌려준다', async () => {
  const post = vi.mocked(client.post).mockResolvedValue({ data: { data: { jobId: 11 } } });
  await expect(publishPost(7, 'key-1')).resolves.toEqual({ jobId: 11 });
  expect(post).toHaveBeenCalledWith('/posts/7/publish', undefined, { headers: { 'Idempotency-Key': 'key-1' } });
});
