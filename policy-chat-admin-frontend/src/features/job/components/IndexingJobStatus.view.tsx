import { RotateCcw } from 'lucide-react';
import { Button } from '@/shared/ui/button';
import { type TagTone, TagView } from '@/shared/ui/Tag.view';
import type { IndexingJob, IndexingJobState } from '../types/job.types';

const STATE: Record<IndexingJobState, { label: string; tone: TagTone }> = {
  QUEUED: { label: '발행 대기', tone: 'gray' },
  RUNNING: { label: '색인 중', tone: 'yellow' },
  VERIFYING: { label: '색인 확인 중', tone: 'yellow' },
  SUCCESS: { label: '발행 완료', tone: 'green' },
  FAILED: { label: '발행 실패', tone: 'red' },
};

interface Props {
  job: IndexingJob;
  isInProgress: boolean;
  isRetrying: boolean;
  onRetry: (jobId: number) => void;
}

/** 발행(색인) 작업의 단계와 진행률을 보인다. 실패하면 오류와 재시도 버튼을 둔다. */
export function IndexingJobStatusView({ job, isInProgress, isRetrying, onRetry }: Props) {
  return (
    <div className="flex items-center justify-end gap-3">
      <div role="status" aria-label="발행 상태" className="flex max-h-24 max-w-md flex-col items-end gap-1 overflow-y-auto">
        <div className="flex items-center gap-2">
          <TagView tone={STATE[job.state].tone}>{STATE[job.state].label}</TagView>
          {isInProgress && <span className="text-sm tabular-nums">{job.processed} / {job.total}</span>}
        </div>
        {job.error && !isInProgress && <p className="text-right text-xs text-destructive wrap-anywhere">{job.error}</p>}
      </div>
      {job.state === 'FAILED' && (
        <Button disabled={isRetrying} onClick={() => onRetry(job.jobId)}>
          <RotateCcw />
          발행 재시도
        </Button>
      )}
    </div>
  );
}
