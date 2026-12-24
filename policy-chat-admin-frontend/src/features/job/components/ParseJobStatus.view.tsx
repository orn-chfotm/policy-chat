import { type TagTone, TagView } from '@/shared/ui/Tag.view';
import type { ParseJobState } from '../types/job.types';

const STATE: Record<ParseJobState, { label: string; tone: TagTone }> = {
  PENDING: { label: '추출 대기', tone: 'gray' },
  RUNNING: { label: '추출 중', tone: 'yellow' },
  SUCCEEDED: { label: '추출 완료', tone: 'green' },
  FAILED: { label: '추출 실패', tone: 'red' },
};

export function ParseJobStatusView({ state }: { state: ParseJobState }) {
  return <TagView tone={STATE[state].tone}>{STATE[state].label}</TagView>;
}
