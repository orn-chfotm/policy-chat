import { expect, it } from 'vitest';
import { validateBoardName } from './boardForm.schema';

it('게시판 이름은 공백이 아닌 100자까지다', () => {
  expect(validateBoardName(' ')).toBe('게시판 이름을 입력해주세요.');
  expect(validateBoardName(` ${'가'.repeat(100)} `)).toBeNull();
  expect(validateBoardName('가'.repeat(101))).toBe('게시판 이름은 100자까지 입력할 수 있습니다.');
});
