import 'server-only';
import { serverGet } from '@/shared/api/server';
import type { ParseJob } from '../types/job.types';

export const getParseJobs = (postId: number) => serverGet<ParseJob[]>(`/api/posts/${postId}/parse-jobs`);
