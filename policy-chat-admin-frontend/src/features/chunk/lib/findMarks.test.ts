import { expect, it } from 'vitest';
import { findChunkMarks, findChunkStart, findQueryMarks } from './findMarks';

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

it('표 본문의 칸을 나눠 찾고 표 밖의 페이지 제목은 표시하지 않는다', () => {
  const page = ['경조 지원 기준', '경조 구분', '지원 금액', '결혼 축하', '오십만원'];
  expect([...findChunkMarks(page, '경조 구분 | 지원 금액\n결혼 축하 | 오십만원')]).toEqual([1, 2, 3, 4]);
});

it('글자 조각 순서가 추출 순서와 달라도 찾는다', () => {
  const page = ['둘째 문장입니다.', '첫째 문장입니다.'];
  expect([...findChunkMarks(page, '첫째 문장입니다.\n둘째 문장입니다.')]).toEqual([0, 1]);
});

it('나란한 단을 한 줄로 합친 글을 단어 묶음으로 나눠 찾는다', () => {
  const page = ['왼쪽 단의 안내문', '왼쪽 단의 이어지는 줄', '오른쪽 단의 설명문'];
  expect([...findChunkMarks(page, '왼쪽 단의 안내문 오른쪽 단의 설명문')]).toEqual([0, 2]);
});

it('고친 줄에서 남은 단어 묶음은 표시하고 고친 단어가 있던 조각은 표시하지 않는다', () => {
  const page = ['직원은 매년', '열흘의', '휴가를 받는다'];
  expect([...findChunkMarks(page, '직원은 매년 보름의 휴가를 받는다')]).toEqual([0, 2]);
});

it('일부 줄만 있는 쪽에서 없는 줄의 단어가 다른 글에 있어도 표시하지 않는다', () => {
  const page = ['근무 시간은 아홉 시부터이다', '수', '출장비는 따로 정한다'];
  expect([...findChunkMarks(page, '근무 시간은 아홉 시부터이다\n수 당직 근무의 보상 기준은 따로 정한다')]).toEqual([0]);
});

it('첫 두 단어가 짧고 바로 이어지지 않아도 더 긴 묶음이 있으면 찾는다', () => {
  const page = ['머리말 안내', '이 수 당직비를 지급'];
  expect([...findChunkMarks(page, '이 수 당직비를 지급 없는말')]).toEqual([1]);
});

it('청크의 시작은 본문 순서로 처음 찾은 글의 조각이다', () => {
  const page = ['가상 사내 규정집', '제2조(범위)', '둘째 조의 첫 문장이다'];
  expect(findChunkStart(page, '제2조(범위)\n둘째 조의 첫 문장이다\n가상 사내 규정집')).toBe(1);
  expect(findChunkStart(page, '쪽에 없는 엉뚱한 글')).toBeUndefined();
});

it('절반 이하라 버린 묶음은 청크의 시작이 아니다', () => {
  const page = ['없는 줄의 조각', '나중에 찾을 줄'];
  expect(findChunkStart(page, '없는 줄의 아주 길고 긴 지어낸 설명 문장\n나중에 찾을 줄')).toBe(1);
});

it('없는 줄에서 단어 하나만 다른 글에 있으면 표시하지 않는다', () => {
  const page = ['근무 시간은 아홉 시부터이다', '담당 부서가 처리한다'];
  expect([...findChunkMarks(page, '근무 시간은 아홉 시부터이다\n이를 처리한다')]).toEqual([0]);
});
