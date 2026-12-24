import { expect, it } from 'vitest';
import { FILE_SIZE_MAX, validateFiles, validatePostTitle } from './postForm.schema';

const file = (name: string, size = 1) => {
  const result = new File(['x'], name);
  Object.defineProperty(result, 'size', { value: size });
  return result;
};

it('제목은 공백이 아닌 200자까지다', () => {
  expect(validatePostTitle('')).toBe('제목을 입력해주세요.');
  expect(validatePostTitle('가'.repeat(200))).toBeNull();
  expect(validatePostTitle('가'.repeat(201))).toBe('제목은 200자까지 입력할 수 있습니다.');
});

it('이미 올린 파일을 합쳐 10개까지 받는다', () => {
  expect(validateFiles([file('a.pdf')], 9)).toBeNull();
  expect(validateFiles([file('a.pdf'), file('b.pdf')], 9)).toContain('10개까지');
});

it('PDF와 20MB 이하만 받는다', () => {
  expect(validateFiles([file('A.PDF', FILE_SIZE_MAX)], 0)).toBeNull();
  expect(validateFiles([file('a.pdf', FILE_SIZE_MAX + 1)], 0)).toContain('20MB');
  expect(validateFiles([file('a.hwp')], 0)).toContain('PDF 파일만');
});
