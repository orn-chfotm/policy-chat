import type { FormErrors } from '@/shared/lib/form.types';
import type { ChunkValues } from '../types/chunk.types';

const TITLE_MAX = 200;
const CLAUSE_NO_MAX = 50;

/** BE의 ChunkNodeRequest와 맞춘다. 본문이 빈 청크는 저장할 수 있고 승인할 때 막힌다. */
export function validateChunk(values: ChunkValues): FormErrors<ChunkValues> {
  const errors: FormErrors<ChunkValues> = {};
  if (values.title.trim() === '') {
    errors.title = '청크 제목을 입력해주세요.';
  } else if (values.title.trim().length > TITLE_MAX) {
    errors.title = `청크 제목은 ${TITLE_MAX}자까지 입력할 수 있습니다.`;
  }
  if (values.type === 'GROUP' && values.content.trim() !== '') {
    errors.content = '그룹에는 본문을 넣을 수 없습니다. 유형을 바꿔주세요.';
  }
  if (values.clauseNo.trim().length > CLAUSE_NO_MAX) {
    errors.clauseNo = `조항 번호는 ${CLAUSE_NO_MAX}자까지 입력할 수 있습니다.`;
  }
  if (values.effectiveFrom !== '' && values.effectiveTo !== '' && values.effectiveTo < values.effectiveFrom) {
    errors.effectiveTo = '시행 종료일은 시작일보다 앞설 수 없습니다.';
  }
  return errors;
}
