import { act, renderHook } from '@testing-library/react';
import { expect, it, vi } from 'vitest';
import { useRequest } from './useRequest';

it('요청 중의 연속 호출은 무시하고 끝나면 다시 받는다', async () => {
  const { result } = renderHook(() => useRequest());
  let finish = () => {};
  const task = vi.fn(() => new Promise<void>((resolve) => { finish = resolve; }));
  await act(async () => {
    const first = result.current.run(task);
    expect(await result.current.run(task)).toBe(false);
    finish();
    expect(await first).toBe(true);
  });
  expect(task).toHaveBeenCalledTimes(1);
  expect(result.current.isPending).toBe(false);
});

it('실패를 넘긴 함수로 처리하고 false를 돌려준다', async () => {
  const { result } = renderHook(() => useRequest());
  const onError = vi.fn();
  await act(async () => {
    expect(await result.current.run(() => Promise.reject(new Error('x')), onError)).toBe(false);
  });
  expect(onError).toHaveBeenCalledOnce();
});
