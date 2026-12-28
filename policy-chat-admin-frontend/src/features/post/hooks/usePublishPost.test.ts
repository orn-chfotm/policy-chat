import { act, renderHook } from '@testing-library/react';
import { AxiosError, type AxiosResponse } from 'axios';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { publishPost } from '../api/post.api';
import { usePublishPost } from './usePublishPost';

vi.mock('../api/post.api', () => ({ publishPost: vi.fn() }));
const publish = vi.mocked(publishPost<{ jobId: number }>);
const job = { jobId: 11 };

beforeEach(() => {
  publish.mockReset();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
  // http://<서버 IP> 접속처럼 randomUUID가 없는 환경. getRandomValues는 실제 구현을 부른다
  const realCrypto = globalThis.crypto;
  vi.stubGlobal('crypto', { getRandomValues: realCrypto.getRandomValues.bind(realCrypto) });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function renderPublish() {
  const onStarted = vi.fn();
  const { result } = renderHook(() => usePublishPost(7, onStarted));
  const press = () => act(async () => {
    await result.current.onPublish();
  });
  return { press, onStarted };
}

const sentKey = (call: number) => publish.mock.calls[call]?.[1];

it('randomUUID가 없어도 1~100자 키로 발행하고 만든 Job을 넘긴다', async () => {
  publish.mockResolvedValueOnce(job);
  const { press, onStarted } = renderPublish();
  await press();
  expect(publish).toHaveBeenCalledWith(7, expect.stringMatching(/^.{1,100}$/));
  expect(onStarted).toHaveBeenCalledWith(job);
});

it('응답을 받지 못해 다시 보내면 같은 키를 쓴다', async () => {
  publish.mockRejectedValueOnce(new AxiosError('Network Error')).mockResolvedValueOnce(job);
  const { press } = renderPublish();
  await press();
  await press();
  expect(publish).toHaveBeenCalledTimes(2);
  expect(sentKey(1)).toBe(sentKey(0));
});

it('성공한 뒤의 새 발행은 다른 키를 쓴다', async () => {
  publish.mockResolvedValue(job);
  const { press } = renderPublish();
  await press();
  await press();
  expect(publish).toHaveBeenCalledTimes(2);
  expect(sentKey(1)).not.toBe(sentKey(0));
});

it('오류 응답을 받은 뒤의 새 발행은 다른 키를 쓴다', async () => {
  publish
    .mockRejectedValueOnce(new AxiosError('', '', undefined, undefined, {
      data: { code: 'POST_INDEXING_IN_PROGRESS', message: '색인 중입니다.', details: [] }, status: 409,
    } as AxiosResponse))
    .mockResolvedValueOnce(job);
  const { press } = renderPublish();
  await press();
  await press();
  expect(publish).toHaveBeenCalledTimes(2);
  expect(sentKey(1)).not.toBe(sentKey(0));
});
