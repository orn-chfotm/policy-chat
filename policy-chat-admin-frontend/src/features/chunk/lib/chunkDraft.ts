import type { ChunkNode, ChunkRelation, ChunkTree, ChunkValues } from '../types/chunk.types';
import { uniqueRelations } from './chunkTree';

/** 지금 고치고 있는 청크 하나. 저장하기 전까지 트리에 넣지 않는다. */
export interface ChunkDraft {
  key: string;
  /** 고치기 전의 청크. 새로 추가하는 청크는 null */
  base: ChunkNode | null;
  values: ChunkValues;
  /** 이 청크에서 시작하는 연관 연결 */
  relations: ChunkRelation[];
}

const EMPTY: ChunkValues = { type: 'CONTENT', title: '', content: '', clauseNo: '', effectiveFrom: '', effectiveTo: '' };
const FIELDS = Object.keys(EMPTY) as (keyof ChunkValues)[];

const toValues = (chunk: ChunkValues) =>
  Object.fromEntries(FIELDS.map((field) => [field, chunk[field]])) as unknown as ChunkValues;
const relationsOf = (tree: ChunkTree, key: string) => tree.relations.filter(({ sourceKey }) => sourceKey === key);
const toKeys = (relations: ChunkRelation[]) =>
  relations.map(({ targetKey, relationType }) => `${targetKey}:${relationType}`).sort().join();

export const newDraft = (key: string): ChunkDraft => ({ key, base: null, values: EMPTY, relations: [] });

export function openDraft(tree: ChunkTree, key: string): ChunkDraft | null {
  const base = tree.chunks.find((chunk) => chunk.key === key);
  return base ? { key, base, values: toValues(base), relations: relationsOf(tree, key) } : null;
}

export function isDirty(tree: ChunkTree, draft: ChunkDraft | null): boolean {
  if (draft === null) {
    return false;
  }
  const before = draft.base ?? EMPTY;
  return FIELDS.some((field) => draft.values[field] !== before[field])
    || toKeys(draft.relations) !== toKeys(relationsOf(tree, draft.key));
}

/** 고친 내용을 반영한 트리. 새 청크는 최상위 맨 뒤에 붙인다. */
export function applyDraft(tree: ChunkTree, draft: ChunkDraft | null): ChunkTree {
  if (draft === null) {
    return tree;
  }
  return {
    ...tree,
    chunks: draft.base === null
      ? [...tree.chunks, { key: draft.key, id: null, parentKey: null, sources: [], ...draft.values }]
      : tree.chunks.map((chunk) => (chunk.key === draft.key ? { ...chunk, ...draft.values } : chunk)),
    relations: uniqueRelations([
      ...tree.relations.filter(({ sourceKey }) => sourceKey !== draft.key),
      ...draft.relations,
    ]),
  };
}

/** 서버의 새 트리로 바꿔도 고치던 청크가 그대로인지 확인한다. 바뀌었으면 덮어쓰지 않아야 한다. */
export function isDraftBaseSame(draft: ChunkDraft, current: ChunkTree, next: ChunkTree): boolean {
  if (draft.base === null) {
    return true;
  }
  const chunk = next.chunks.find(({ key }) => key === draft.key);
  return chunk !== undefined
    && JSON.stringify(chunk) === JSON.stringify(current.chunks.find(({ key }) => key === draft.key))
    && toKeys(relationsOf(current, draft.key)) === toKeys(relationsOf(next, draft.key));
}
