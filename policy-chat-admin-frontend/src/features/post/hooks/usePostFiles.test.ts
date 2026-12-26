import { act, renderHook } from '@testing-library/react';
import { AxiosError, type AxiosResponse } from 'axios';
import { beforeEach, expect, it, vi } from 'vitest';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { removeFile } from '../api/post.api';
import { usePostFiles } from './usePostFiles';

const refresh = vi.hoisted(() => vi.fn());
vi.mock('next/navigation', () => ({ useRouter: () => ({ refresh }) }));
vi.mock('../api/post.api', () => ({ removeFile: vi.fn(), uploadFiles: vi.fn() }));
const remove = vi.mocked(removeFile);

beforeEach(() => {
  remove.mockReset();
  refresh.mockReset();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
});

it('지울 파일이 없어 404를 받으면 BE 문구를 오류 알림으로 보인다', async () => {
  const message = '이미 삭제된 파일입니다.';
  remove.mockRejectedValueOnce(new AxiosError('', '', undefined, undefined, {
    data: { code: 'POST_FILE_DELETE_FAILED', message, details: [] }, status: 404,
  } as AxiosResponse));
  const onChanged = vi.fn();
  const { result } = renderHook(() => usePostFiles(7, 1, onChanged));
  await act(async () => {
    await result.current.onRemove(9);
  });
  expect(remove).toHaveBeenCalledWith(7, 9);
  expect(noticeStore.get().map(({ message: text, kind }) => ({ text, kind }))).toEqual([{ text: message, kind: 'error' }]);
  expect(onChanged).not.toHaveBeenCalled();
});
