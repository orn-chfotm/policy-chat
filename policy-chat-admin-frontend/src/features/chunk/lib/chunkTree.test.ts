import { describe, expect, it } from 'vitest';
import type { ChunkNode, ChunkTree } from '../types/chunk.types';
import {
  canMove, findMergeTarget, getDropPosition, mergeWithNext, moveChunk, removeChunk, splitChunk, toChunkTree, toUpdateRequest,
} from './chunkTree';

const node = (key: string, parentKey: string | null = null, extra: Partial<ChunkNode> = {}): ChunkNode => ({
  key, id: null, parentKey, type: 'CONTENT', title: key, content: `본문 ${key}`, clauseNo: '', effectiveFrom: '',
  effectiveTo: '', sources: [], ...extra,
});
const tree = (chunks: ChunkNode[], relations: ChunkTree['relations'] = []): ChunkTree => ({ updatedAt: 't', chunks, relations });
const shape = (chunks: ChunkNode[]) => chunks.map(({ key, parentKey }) => (parentKey === null ? key : `${parentKey}>${key}`));

// a ─ a1 ─ a11, a2 / b
const chunks = [node('a'), node('a1', 'a'), node('a11', 'a1'), node('a2', 'a'), node('b')];

describe('옮기기', () => {
  it('자기 자신과 자기 하위로는 옮길 수 없다', () => {
    expect(canMove(chunks, 'a', 'a')).toBe(false);
    expect(canMove(chunks, 'a', 'a11')).toBe(false);
    expect(canMove(chunks, 'a', 'b')).toBe(true);
    expect(canMove(chunks, 'a1', null)).toBe(true);
    expect(getDropPosition(chunks, 'a', 'a2', 0)).toBeNull();
  });

  it('하위 청크를 함께 옮긴다', () => {
    const down = getDropPosition(chunks, 'a', 'b', 0);
    expect(down).toEqual({ index: 1, depth: 0, parentKey: null });
    expect(shape(moveChunk(chunks, 'a', down!))).toEqual(['b', 'a', 'a>a1', 'a1>a11', 'a>a2']);
  });

  it('위로 끌면 가리킨 청크의 앞에 놓는다', () => {
    const up = getDropPosition(chunks, 'b', 'a', 0);
    expect(shape(moveChunk(chunks, 'b', up!))).toEqual(['b', 'a', 'a>a1', 'a1>a11', 'a>a2']);
  });

  it('제자리에서 오른쪽으로 끌면 앞 청크의 하위가 된다', () => {
    expect(getDropPosition(chunks, 'b', 'b', 1)?.parentKey).toBe('a');
    expect(getDropPosition(chunks, 'b', 'b', 2)?.parentKey).toBe('a2');
    // 앞 청크보다 두 단계 아래로는 갈 수 없다
    expect(getDropPosition(chunks, 'b', 'b', 9)).toEqual({ index: 4, depth: 2, parentKey: 'a2' });
  });

  it('왼쪽으로 끌어도 뒤 청크의 부모를 끊지 않는다', () => {
    expect(getDropPosition(chunks, 'a1', 'a1', -1)).toEqual({ index: 1, depth: 1, parentKey: 'a' });
    expect(getDropPosition(chunks, 'a2', 'a2', -1)).toEqual({ index: 3, depth: 0, parentKey: null });
  });
});

describe('지우기', () => {
  it('하위 청크는 한 단계 위로 올리고 연결은 지운다', () => {
    const result = removeChunk(tree(chunks, [
      { sourceKey: 'b', targetKey: 'a1', relationType: 'COMMON' },
      { sourceKey: 'b', targetKey: 'a2', relationType: 'COMMON' },
    ]), 'a1');
    expect(shape(result.chunks)).toEqual(['a', 'a>a11', 'a>a2', 'b']);
    expect(result.relations).toEqual([{ sourceKey: 'b', targetKey: 'a2', relationType: 'COMMON' }]);
  });
});

describe('나누기', () => {
  it('뒷부분을 하위 청크 다음의 형제로 만든다', () => {
    const source = { fileId: 1, pageStart: 2, pageEnd: 3 };
    const target = [node('a', null, { id: 7, content: '앞\n뒤', clauseNo: '제1조', sources: [source] }), node('a1', 'a'), node('b')];
    const result = splitChunk(target, 'a', 2, 'new')!;
    expect(shape(result)).toEqual(['a', 'a>a1', 'new', 'b']);
    expect(result[0]).toMatchObject({ id: 7, content: '앞' });
    expect(result[2]).toMatchObject({ id: null, title: 'a (2)', content: '뒤', clauseNo: '제1조', sources: [source] });
  });

  it('한쪽이 비면 나누지 않고, 새 제목은 200자를 넘지 않는다', () => {
    const target = [node('a', null, { title: '가'.repeat(200), content: '앞 뒤' })];
    expect(splitChunk(target, 'a', 0, 'new')).toBeNull();
    expect(splitChunk(target, 'a', 3, 'new')).toBeNull();
    expect(splitChunk(target, 'a', 1, 'new')![1]!.title).toHaveLength(200);
  });
});

describe('합치기', () => {
  it('본문, 출처, 하위 청크, 연결을 앞 청크로 옮긴다', () => {
    const page = (pageStart: number) => ({ fileId: 1, pageStart, pageEnd: pageStart });
    const result = mergeWithNext(tree(
      [node('a', null, { sources: [page(1)] }), node('a1', 'a'), node('b', null, { sources: [page(1), page(2)] }), node('b1', 'b')],
      [
        { sourceKey: 'a', targetKey: 'b', relationType: 'COMMON' },
        { sourceKey: 'b1', targetKey: 'a', relationType: 'REFERENCE' },
        { sourceKey: 'b1', targetKey: 'b', relationType: 'REFERENCE' },
      ],
    ), 'a');
    expect(shape(result.chunks)).toEqual(['a', 'a>a1', 'a>b1']);
    expect(result.chunks[0]).toMatchObject({ content: '본문 a\n본문 b', sources: [page(1), page(2)] });
    expect(result.relations).toEqual([{ sourceKey: 'b1', targetKey: 'a', relationType: 'REFERENCE' }]);
  });

  it('다음 형제가 없거나 그룹이면 합칠 수 없다', () => {
    expect(findMergeTarget(chunks, 'a1')?.key).toBe('a2');
    expect(findMergeTarget(chunks, 'a2')).toBeNull();
    expect(findMergeTarget([node('a'), node('g', null, { type: 'GROUP' })], 'a')).toBeNull();
  });
});

it('응답을 편집기 값으로 바꾸고 저장할 때 빈 값을 null로 되돌린다', () => {
  const converted = toChunkTree({
    updatedAt: 't',
    chunks: [
      { id: 1, parentId: null, type: 'GROUP', title: 'g', content: '', clauseNo: null, effectiveFrom: null, effectiveTo: null,
        sources: [{ sourceKind: 'MANUAL', fileId: null, pageStart: null, pageEnd: null }] },
      { id: 2, parentId: 1, type: 'CONTENT', title: 'c', content: 'x', clauseNo: '제1조', effectiveFrom: '2026-01-01', effectiveTo: null,
        sources: [{ sourceKind: 'PDF', fileId: 3, pageStart: 1, pageEnd: 2 }] },
    ],
    relations: [{ sourceChunkId: 2, targetChunkId: 1, relationType: 'COMMON' }],
  });
  expect(converted.chunks[1]).toMatchObject({ key: '2', parentKey: '1', effectiveTo: '' });
  const request = toUpdateRequest(converted);
  expect(request.chunks[0]).toMatchObject({ key: '1', id: 1, clauseNo: null, sources: [] });
  expect(request.chunks[1]).toMatchObject({ clauseNo: '제1조', effectiveTo: null, sources: [{ fileId: 3, pageStart: 1, pageEnd: 2 }] });
  expect(request.relations).toEqual([{ sourceKey: '2', targetKey: '1', relationType: 'COMMON' }]);
});
