import { act, renderHook } from '@testing-library/react';
import { AxiosError, type AxiosResponse } from 'axios';
import { beforeEach, expect, it, vi } from 'vitest';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { changeBoardStatus } from '../api/board.api';
import type { Board } from '../types/board.types';
import { useBoardStatus } from './useBoardStatus';

const refresh = vi.hoisted(() => vi.fn());
vi.mock('next/navigation', () => ({ useRouter: () => ({ refresh }) }));
vi.mock('../api/board.api', () => ({ changeBoardStatus: vi.fn() }));
const change = vi.mocked(changeBoardStatus);

const board = { id: 3, name: '인사', status: 'ACTIVE' } as Board;

beforeEach(() => {
  change.mockReset();
  refresh.mockReset();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
});

it('수정할 게시판이 없어 404를 받으면 BE 문구를 오류 알림으로 보이고 화면을 새로 그리지 않는다', async () => {
  const message = '수정할 게시판이 없습니다. 이미 삭제되었을 수 있습니다.';
  change.mockRejectedValueOnce(new AxiosError('', '', undefined, undefined, {
    data: { code: 'BOARD_UPDATE_FAILED', message, details: [] }, status: 404,
  } as AxiosResponse));
  const { result } = renderHook(() => useBoardStatus(board));
  await act(async () => {
    await result.current.onToggle();
  });
  expect(noticeStore.get().map(({ message: text, kind }) => ({ text, kind }))).toEqual([{ text: message, kind: 'error' }]);
  expect(refresh).not.toHaveBeenCalled();
});
