import { client } from '@/shared/api/client';
import type { SuccessResponse } from '@/shared/api/response.types';
import type { ParseJob } from '../types/job.types';

export async function fetchParseJobs(postId: number) {
  return (await client.get<SuccessResponse<ParseJob[]>>(`/posts/${postId}/parse-jobs`)).data.data;
}

export async function retryParseJob(postId: number, jobId: number) {
  await client.post(`/posts/${postId}/parse-jobs/${jobId}/retry`);
}
