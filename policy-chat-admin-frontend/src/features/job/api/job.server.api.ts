import 'server-only';
import { serverGet } from '@/shared/api/server';
import type { IndexingJob, ParseJob } from '../types/job.types';

export const getParseJobs = (postId: number) => serverGet<ParseJob[]>(`/api/posts/${postId}/parse-jobs`);

/** 최근 것이 먼저다. */
export const getIndexingJobs = (postId: number) => serverGet<IndexingJob[]>(`/api/posts/${postId}/indexing-jobs`);
