import { expect, it } from 'vitest';
import type { ChunkValues } from '../types/chunk.types';
import { validateChunk } from './chunkForm.schema';

const valid: ChunkValues = { type: 'CONTENT', title: '제목', content: '', clauseNo: '', effectiveFrom: '', effectiveTo: '' };

it('제목은 공백이 아닌 200자, 조항 번호는 50자까지다', () => {
  expect(validateChunk({ ...valid, title: '가'.repeat(200), clauseNo: '가'.repeat(50) })).toEqual({});
  expect(validateChunk({ ...valid, title: ' ' }).title).toBe('청크 제목을 입력해주세요.');
  expect(validateChunk({ ...valid, title: '가'.repeat(201) }).title).toContain('200자');
  expect(validateChunk({ ...valid, clauseNo: '가'.repeat(51) }).clauseNo).toContain('50자');
});

it('그룹의 본문과 거꾸로 된 시행일을 막는다', () => {
  expect(validateChunk({ ...valid, type: 'GROUP', content: ' ' })).toEqual({});
  expect(validateChunk({ ...valid, type: 'GROUP', content: '본문' }).content).toContain('그룹에는');
  expect(validateChunk({ ...valid, effectiveFrom: '2026-01-01', effectiveTo: '2026-01-01' })).toEqual({});
  expect(validateChunk({ ...valid, effectiveFrom: '2026-01-02', effectiveTo: '2026-01-01' }).effectiveTo).toContain('앞설 수 없습니다');
});
