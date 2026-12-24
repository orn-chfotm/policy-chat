import { expect, it, vi } from 'vitest';
import { client } from '@/shared/api/client';
import { fetchIndexingJob, retryIndexingJob } from './job.api';

vi.mock('@/shared/api/client', () => ({ client: { get: vi.fn(), post: vi.fn() } }));

const job = { jobId: 11, postId: 7, state: 'QUEUED', attempt: 1, total: 42, processed: 0, error: null };

it('색인 Job 하나를 조회한다', async () => {
  const get = vi.mocked(client.get).mockResolvedValue({ data: { data: job } });
  await expect(fetchIndexingJob(11)).resolves.toEqual(job);
  expect(get).toHaveBeenCalledWith('/jobs/11');
});

it('색인 Job을 재시도하고 응답의 Job을 돌려준다', async () => {
  const post = vi.mocked(client.post).mockResolvedValue({ data: { data: job } });
  await expect(retryIndexingJob(11)).resolves.toEqual(job);
  expect(post).toHaveBeenCalledWith('/jobs/11/retry');
});
