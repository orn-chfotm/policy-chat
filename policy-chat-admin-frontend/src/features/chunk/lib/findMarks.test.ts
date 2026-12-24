import { expect, it } from 'vitest';
import { findChunkMarks, findQueryMarks } from './findMarks';

const items = ['제1조', ' ', '(목적) 이 규정은', '연차', '휴가를 정한다.', '제2조(범위)', '모든 임직원', '표', '연차휴가'];

it('띄어쓰기가 달라도 여러 조각에 걸친 검색어를 모두 찾는다', () => {
  expect([...findQueryMarks(items, '연차 휴가')]).toEqual([3, 4, 8]);
  expect([...findQueryMarks(items, '없음')]).toEqual([]);
  expect([...findQueryMarks(items, ' ')]).toEqual([]);
});

it('청크의 줄을 순서대로 찾고 고친 줄은 건너뛴다', () => {
  expect([...findChunkMarks(items, '제1조(목적)\n이 규정은 연차휴가를 정한다.')]).toEqual([0, 1, 2, 3, 4]);
  expect([...findChunkMarks(items, '제2조(범위)\n모든 직원\n표')]).toEqual([5]);
});
