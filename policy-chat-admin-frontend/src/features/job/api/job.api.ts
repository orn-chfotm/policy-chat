import { client } from '@/shared/api/client';
import type { SuccessResponse } from '@/shared/api/response.types';
import type { IndexingJob, ParseJob } from '../types/job.types';

export async function fetchParseJobs(postId: number) {
  return (await client.get<SuccessResponse<ParseJob[]>>(`/posts/${postId}/parse-jobs`)).data.data;
}

export async function retryParseJob(postId: number, jobId: number) {
  await client.post(`/posts/${postId}/parse-jobs/${jobId}/retry`);
}

export async function fetchIndexingJob(jobId: number) {
  return (await client.get<SuccessResponse<IndexingJob>>(`/jobs/${jobId}`)).data.data;
}

export async function retryIndexingJob(jobId: number) {
  return (await client.post<SuccessResponse<IndexingJob>>(`/jobs/${jobId}/retry`)).data.data;
}
