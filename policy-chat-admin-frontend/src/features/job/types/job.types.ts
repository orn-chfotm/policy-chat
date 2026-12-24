export type ParseJobState = 'PENDING' | 'RUNNING' | 'SUCCEEDED' | 'FAILED';

export interface ParseJob {
  jobId: number;
  fileId: number;
  state: ParseJobState;
  attempt: number;
  error: string | null;
}

export const isInProgress = ({ state }: ParseJob) => state === 'PENDING' || state === 'RUNNING';
