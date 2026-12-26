export type ParseJobState = 'PENDING' | 'RUNNING' | 'SUCCEEDED' | 'FAILED';

export interface ParseJob {
  jobId: number;
  fileId: number;
  state: ParseJobState;
  attempt: number;
  error: string | null;
}

export const isInProgress = ({ state }: ParseJob) => state === 'PENDING' || state === 'RUNNING';

export type IndexingJobState = 'QUEUED' | 'RUNNING' | 'VERIFYING' | 'SUCCESS' | 'FAILED';

export interface IndexingJob {
  jobId: number;
  postId: number;
  state: IndexingJobState;
  attempt: number;
  total: number;
  processed: number;
  error: string | null;
}

export const isIndexing = ({ state }: IndexingJob) => state !== 'SUCCESS' && state !== 'FAILED';
