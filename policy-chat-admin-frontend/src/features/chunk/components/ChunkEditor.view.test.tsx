import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, type AxiosResponse } from 'axios';
import { beforeEach, expect, it, vi } from 'vitest';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';
import { saveChunkTree } from '../api/chunk.api';
import { useChunkEditor } from '../hooks/useChunkEditor';
import type { ChunkNode, ChunkTree } from '../types/chunk.types';
import { ChunkEditorView } from './ChunkEditor.view';

const refresh = vi.hoisted(() => vi.fn());
vi.mock('next/navigation', () => ({ useRouter: () => ({ refresh }) }));
vi.mock('../api/chunk.api', () => ({ saveChunkTree: vi.fn() }));
const save = vi.mocked(saveChunkTree);

const node = (id: number, title: string, content: string): ChunkNode => ({
  key: String(id), id, parentKey: null, type: 'CONTENT', title, content, clauseNo: '', effectiveFrom: '', effectiveTo: '', sources: [],
});
const serverTree: ChunkTree = {
  updatedAt: '2026-12-24T00:00:00Z', chunks: [node(1, '목적', '첫 본문'), node(2, '범위', '둘째 본문')], relations: [],
};

function Editor({ tree = serverTree, isReadOnly = false }: { tree?: ChunkTree; isReadOnly?: boolean }) {
  return <ChunkEditorView editor={useChunkEditor(7, tree, isReadOnly)} primaryAction={<button type="button">승인</button>} />;
}

const content = (number: number) => screen.getByLabelText<HTMLTextAreaElement>(`CHUNK-00${number} 본문`);
const dialog = () => screen.findByRole('alertdialog');

function failWith(code: string) {
  save.mockRejectedValueOnce(new AxiosError('', '', undefined, undefined, {
    data: { code, message: code, details: [] }, status: 409,
  } as AxiosResponse));
}

beforeEach(() => {
  save.mockReset();
  noticeStore.get().forEach(({ id }) => dismissNotice(id));
  save.mockImplementation(async (_postId, tree) => ({
    ...tree,
    updatedAt: '2026-12-24T00:01:00Z',
    chunks: tree.chunks.map((chunk, index) => ({ ...chunk, id: chunk.id ?? 100 + index, key: String(chunk.id ?? 100 + index) })),
  }));
  vi.spyOn(document, 'hasFocus').mockReturnValue(true);
});

it('고치지 않고 나가면 묻지 않는다', async () => {
  const user = userEvent.setup();
  render(<Editor />);
  await user.click(content(1));
  await user.click(content(2));
  expect(screen.queryByRole('alertdialog')).toBeNull();
  expect(save).not.toHaveBeenCalled();
});

it('고친 채 나가면 묻고, 취소하면 고치기 전으로 되돌린 뒤 누른 곳으로 간다', async () => {
  const user = userEvent.setup();
  render(<Editor />);
  await user.type(content(1), ' 추가');
  expect(content(1).value).toBe('첫 본문 추가');
  await user.click(content(2));
  await user.click(within(await dialog()).getByRole('button', { name: '취소' }));
  expect(content(1).value).toBe('첫 본문');
  expect(save).not.toHaveBeenCalled();
  await waitFor(() => expect(document.activeElement).toBe(content(2)));
});

it('저장을 고르면 트리 전체를 보내고 다음 저장에 새 수정 시각을 쓴다', async () => {
  const user = userEvent.setup();
  render(<Editor />);
  await user.type(content(1), '!');
  await user.click(content(2));
  await user.click(within(await dialog()).getByRole('button', { name: '저장' }));
  await waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
  expect(save).toHaveBeenCalledTimes(1);
  expect(save.mock.calls[0]![1].chunks.map((chunk) => chunk.content)).toEqual(['첫 본문!', '둘째 본문']);
  expect(content(1).value).toBe('첫 본문!');

  await user.type(content(2), '?');
  await user.click(screen.getByRole('button', { name: '저장' }));
  await waitFor(() => expect(save).toHaveBeenCalledTimes(2));
  expect(save.mock.calls[1]![1].updatedAt).toBe('2026-12-24T00:01:00Z');
  // 저장 버튼은 묻지 않고 바로 저장한다
  expect(screen.queryByRole('alertdialog')).toBeNull();
});

it('Esc를 누르면 고친 내용을 두고 계속 고친다', async () => {
  const user = userEvent.setup();
  render(<Editor />);
  await user.type(content(1), '!');
  await user.click(content(2));
  await dialog();
  await user.keyboard('{Escape}');
  await waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
  expect(content(1).value).toBe('첫 본문!');
});

it('제목이 비면 저장하지 않고 그 청크로 돌아간다', async () => {
  const user = userEvent.setup();
  render(<Editor />);
  await user.clear(screen.getByLabelText('CHUNK-001 제목'));
  await user.click(content(2));
  await user.click(within(await dialog()).getByRole('button', { name: '저장' }));
  expect(await screen.findByText('청크 제목을 입력해주세요.')).toBeTruthy();
  expect(save).not.toHaveBeenCalled();
  await waitFor(() => expect(document.activeElement).toBe(screen.getByLabelText('CHUNK-001 제목')));
});

it('다른 곳에서 먼저 저장했으면 알리고 입력한 내용을 지우지 않는다', async () => {
  const user = userEvent.setup();
  failWith('POST_EDIT_CONFLICT');
  render(<Editor />);
  await user.type(content(1), '!');
  await user.click(screen.getByRole('button', { name: '저장' }));
  expect(await screen.findByText(/다른 곳에서 먼저 수정/)).toBeTruthy();
  expect(content(1).value).toBe('첫 본문!');
  await user.click(screen.getByRole('button', { name: '최신 내용 불러오기' }));
  expect(refresh).toHaveBeenCalled();
  expect(content(1).value).toBe('첫 본문');
});

it('저장할 게시글이 없어 404를 받으면 BE 문구를 오류 알림으로 보이고 입력한 내용을 지우지 않는다', async () => {
  const message = '수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다.';
  const user = userEvent.setup();
  save.mockRejectedValueOnce(new AxiosError('', '', undefined, undefined, {
    data: { code: 'POST_UPDATE_FAILED', message, details: [] }, status: 404,
  } as AxiosResponse));
  render(<Editor />);
  await user.type(content(1), '!');
  await user.click(screen.getByRole('button', { name: '저장' }));
  await waitFor(() =>
    expect(noticeStore.get().map(({ message: text, kind }) => ({ text, kind }))).toEqual([{ text: message, kind: 'error' }]));
  expect(content(1).value).toBe('첫 본문!');
});

it('고치는 동안 추출이 끝나 청크가 늘어도 고치던 내용을 유지한다', async () => {
  const user = userEvent.setup();
  const { rerender } = render(<Editor />);
  await user.type(content(1), '!');
  rerender(<Editor tree={{ ...serverTree, updatedAt: '2026-12-24T00:00:30Z', chunks: [...serverTree.chunks, node(3, '추가', '셋째')] }} />);
  expect(content(1).value).toBe('첫 본문!');
  await user.click(screen.getByRole('button', { name: '저장' }));
  expect(save.mock.calls[0]![1]).toMatchObject({ updatedAt: '2026-12-24T00:00:30Z', chunks: [{ content: '첫 본문!' }, {}, { content: '셋째' }] });
});

it('고치던 청크가 다른 곳에서 바뀌었으면 덮어쓰지 않는다', async () => {
  const user = userEvent.setup();
  const { rerender } = render(<Editor />);
  await user.type(content(1), '!');
  rerender(<Editor tree={{ ...serverTree, updatedAt: '2026-12-24T00:00:30Z', chunks: [node(1, '목적', '남이 고침'), node(2, '범위', '둘째 본문')] }} />);
  expect(screen.getByText(/다른 곳에서 먼저 수정/)).toBeTruthy();
  await user.click(screen.getByRole('button', { name: '저장' }));
  // 옛 수정 시각을 보내 서버가 409로 막게 한다
  expect(save.mock.calls[0]![1].updatedAt).toBe(serverTree.updatedAt);
});

it('새 청크는 취소하면 사라지고 저장하면 남는다', async () => {
  const user = userEvent.setup();
  render(<Editor />);
  for (const action of ['취소', '저장']) {
    await user.click(screen.getByRole('button', { name: '청크 추가' }));
    await waitFor(() => expect(document.activeElement).toBe(screen.getByLabelText('CHUNK-003 제목')));
    await user.keyboard('별표');
    await user.click(content(1));
    await user.click(within(await dialog()).getByRole('button', { name: action }));
    await waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
    expect(screen.queryByLabelText('CHUNK-003 제목') === null).toBe(action === '취소');
  }
});

it('연관 청크를 골라 연결하고 커서 위치에서 나눈다', async () => {
  const user = userEvent.setup();
  render(<Editor />);
  await user.click(screen.getByRole('button', { name: 'CHUNK-001 상세 열기' }));
  await user.selectOptions(screen.getByLabelText('함께 읽을 청크'), '2');
  await user.selectOptions(screen.getByLabelText('연결 종류'), 'EXCEPTION');
  await user.click(screen.getByRole('button', { name: '연관 청크 추가' }));
  // 누른 버튼이 꺼져도 나간 것으로 보지 않고, 카드를 벗어나면 묻는다
  expect(screen.queryByRole('alertdialog')).toBeNull();
  await user.click(content(2));
  await dialog();
  await user.keyboard('{Escape}');
  await waitFor(() => expect(document.activeElement).toBe(screen.getByLabelText('CHUNK-001 제목')));
  content(1).setSelectionRange(2, 2);
  await user.click(screen.getByRole('button', { name: '커서에서 나누기' }));
  await waitFor(() => expect(save).toHaveBeenCalledTimes(1));
  const saved = save.mock.calls[0]![1];
  expect(saved.relations).toEqual([{ sourceKey: '1', targetKey: '2', relationType: 'EXCEPTION' }]);
  expect(saved.chunks.map((chunk) => chunk.content)).toEqual(['첫', '본문', '둘째 본문']);
});

it('삭제는 확인을 받고 바로 저장한다', async () => {
  const user = userEvent.setup();
  render(<Editor />);
  await user.click(screen.getByRole('button', { name: 'CHUNK-001 삭제' }));
  await user.click(within(await dialog()).getByRole('button', { name: '삭제' }));
  await waitFor(() => expect(screen.queryByLabelText('CHUNK-002 본문')).toBeNull());
  expect(save.mock.calls[0]![1].chunks.map(({ key }) => key)).toEqual(['2']);
});

it('작성 중이 아니면 읽기만 할 수 있다', () => {
  render(<Editor isReadOnly />);
  expect(content(1).readOnly).toBe(true);
  for (const name of ['저장', '청크 추가', 'CHUNK-001 삭제', 'CHUNK-001 끌어서 옮기기']) {
    expect(screen.queryByRole('button', { name })).toBeNull();
  }
});
