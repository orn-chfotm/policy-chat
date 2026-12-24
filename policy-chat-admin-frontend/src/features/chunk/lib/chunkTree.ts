import type { ChunkNode, ChunkRelation, ChunkTree, ChunkTreeResponse } from '../types/chunk.types';

/** BE 응답을 편집기의 트리로 바꾼다. */
export function toChunkTree({ updatedAt, chunks, relations }: ChunkTreeResponse): ChunkTree {
  return {
    updatedAt,
    chunks: chunks.map((chunk) => ({
      key: String(chunk.id),
      id: chunk.id,
      parentKey: chunk.parentId === null ? null : String(chunk.parentId),
      type: chunk.type,
      title: chunk.title,
      content: chunk.content,
      clauseNo: chunk.clauseNo ?? '',
      effectiveFrom: chunk.effectiveFrom ?? '',
      effectiveTo: chunk.effectiveTo ?? '',
      sources: chunk.sources.flatMap(({ fileId, pageStart, pageEnd }) =>
        fileId === null || pageStart === null || pageEnd === null ? [] : [{ fileId, pageStart, pageEnd }]),
    })),
    relations: relations.map(({ sourceChunkId, targetChunkId, relationType }) => ({
      sourceKey: String(sourceChunkId),
      targetKey: String(targetChunkId),
      relationType,
    })),
  };
}

/** 저장 요청 본문. 비운 입력창은 null로 보낸다. */
export function toUpdateRequest({ updatedAt, chunks, relations }: ChunkTree) {
  return {
    updatedAt,
    chunks: chunks.map((chunk) => ({
      ...chunk,
      title: chunk.title.trim(),
      clauseNo: chunk.clauseNo.trim() || null,
      effectiveFrom: chunk.effectiveFrom || null,
      effectiveTo: chunk.effectiveTo || null,
    })),
    relations,
  };
}

/** key별 깊이. 최상위는 0이다. 부모가 자식보다 먼저 와야 한다. */
export function getDepths(chunks: ChunkNode[]): Map<string, number> {
  const depths = new Map<string, number>();
  for (const { key, parentKey } of chunks) {
    depths.set(key, parentKey === null ? 0 : (depths.get(parentKey) ?? 0) + 1);
  }
  return depths;
}

/** 청크와 그 모든 하위 청크의 key. */
export function getSubtreeKeys(chunks: ChunkNode[], key: string): Set<string> {
  const keys = new Set([key]);
  for (const chunk of chunks) {
    if (chunk.parentKey !== null && keys.has(chunk.parentKey)) {
      keys.add(chunk.key);
    }
  }
  return keys;
}

/** 새 부모가 자기 자신이나 자기 하위가 아니면 옮길 수 있다. */
export function canMove(chunks: ChunkNode[], key: string, newParentKey: string | null): boolean {
  return newParentKey === null || !getSubtreeKeys(chunks, key).has(newParentKey);
}

/** 끌고 있는 청크를 놓을 위치. index는 끄는 묶음을 뺀 목록에서의 자리다. */
export interface DropPosition {
  index: number;
  depth: number;
  parentKey: string | null;
}

/**
 * 끄는 위치에서 놓을 부모와 깊이를 정한다. 깊이는 앞 청크의 한 단계 아래부터 뒤 청크의 깊이까지로 제한한다.
 *
 * @param overKey 포인터가 가리키는 청크
 * @param depthOffset 가로로 끈 거리를 들여쓰기 단계로 바꾼 값
 * @returns 자기 묶음의 하위를 가리키면 null
 */
export function getDropPosition(
  chunks: ChunkNode[], activeKey: string, overKey: string, depthOffset: number,
): DropPosition | null {
  const moving = getSubtreeKeys(chunks, activeKey);
  if (overKey !== activeKey && moving.has(overKey)) {
    return null;
  }
  const rest = chunks.filter(({ key }) => !moving.has(key));
  const activeIndex = chunks.findIndex(({ key }) => key === activeKey);
  const overIndex = chunks.findIndex(({ key }) => key === overKey);
  // 아래로 끌면 가리킨 청크의 뒤, 위로 끌면 앞에 놓는다
  const index = overKey === activeKey
    ? activeIndex
    : rest.findIndex(({ key }) => key === overKey) + (overIndex > activeIndex ? 1 : 0);

  const depths = getDepths(chunks);
  const depthOf = (chunk: ChunkNode | undefined) => (chunk ? depths.get(chunk.key) ?? 0 : null);
  const max = (depthOf(rest[index - 1]) ?? -1) + 1;
  const min = depthOf(rest[index]) ?? 0;
  const depth = Math.min(max, Math.max(min, (depths.get(activeKey) ?? 0) + depthOffset));

  const parent = rest.slice(0, index).findLast((chunk) => depthOf(chunk) === depth - 1);
  return { index, depth, parentKey: depth === 0 ? null : parent?.key ?? null };
}

/** 청크를 하위 청크와 함께 옮긴다. */
export function moveChunk(chunks: ChunkNode[], key: string, { index, parentKey }: DropPosition): ChunkNode[] {
  if (!canMove(chunks, key, parentKey)) {
    return chunks;
  }
  const moving = getSubtreeKeys(chunks, key);
  const block = chunks
    .filter((chunk) => moving.has(chunk.key))
    .map((chunk) => (chunk.key === key ? { ...chunk, parentKey } : chunk));
  const rest = chunks.filter((chunk) => !moving.has(chunk.key));
  return [...rest.slice(0, index), ...block, ...rest.slice(index)];
}

/** 청크를 지운다. 하위 청크는 지우지 않고 한 단계 위로 올린다. */
export function removeChunk(tree: ChunkTree, key: string): ChunkTree {
  const removed = tree.chunks.find((chunk) => chunk.key === key);
  return {
    ...tree,
    chunks: tree.chunks
      .filter((chunk) => chunk.key !== key)
      .map((chunk) => (chunk.parentKey === key ? { ...chunk, parentKey: removed?.parentKey ?? null } : chunk)),
    relations: tree.relations.filter(({ sourceKey, targetKey }) => sourceKey !== key && targetKey !== key),
  };
}

/**
 * 본문을 position에서 둘로 나눈다. 뒷부분은 같은 부모의 바로 다음 청크가 되고 하위 청크는 앞 청크에 남는다.
 *
 * @returns 어느 한쪽이라도 비면 null
 */
export function splitChunk(chunks: ChunkNode[], key: string, position: number, newKey: string): ChunkNode[] | null {
  const chunk = chunks.find((candidate) => candidate.key === key);
  const front = chunk?.content.slice(0, position).trimEnd() ?? '';
  const back = chunk?.content.slice(position).trimStart() ?? '';
  if (!chunk || front.trim() === '' || back === '') {
    return null;
  }
  const suffix = ' (2)';
  const next: ChunkNode = {
    ...chunk,
    key: newKey,
    id: null,
    title: chunk.title.trim().slice(0, 200 - suffix.length) + suffix,
    content: back,
  };
  const subtree = getSubtreeKeys(chunks, key);
  const end = chunks.findLastIndex((candidate) => subtree.has(candidate.key)) + 1;
  return [...chunks.slice(0, end), next, ...chunks.slice(end)]
    .map((candidate) => (candidate.key === key ? { ...candidate, content: front } : candidate));
}

/** 같은 부모의 다음 청크. 그룹은 본문이 없어 합칠 수 없다. */
export function findMergeTarget(chunks: ChunkNode[], key: string): ChunkNode | null {
  const index = chunks.findIndex((chunk) => chunk.key === key);
  const chunk = chunks[index];
  const next = chunks.slice(index + 1).find((candidate) => candidate.parentKey === chunk?.parentKey);
  return chunk && next && chunk.type !== 'GROUP' && next.type !== 'GROUP' ? next : null;
}

/** 다음 형제 청크를 이 청크에 합친다. 본문, 출처, 하위 청크, 연관 연결을 모두 옮긴다. */
export function mergeWithNext(tree: ChunkTree, key: string): ChunkTree {
  const next = findMergeTarget(tree.chunks, key);
  if (!next) {
    return tree;
  }
  const rename = (candidate: string) => (candidate === next.key ? key : candidate);
  return {
    ...tree,
    chunks: tree.chunks.filter((chunk) => chunk.key !== next.key).map((chunk) => {
      if (chunk.key === key) {
        return {
          ...chunk,
          content: [chunk.content.trimEnd(), next.content.trimStart()].filter(Boolean).join('\n'),
          sources: uniqueBy([...chunk.sources, ...next.sources],
            ({ fileId, pageStart, pageEnd }) => `${fileId}:${pageStart}:${pageEnd}`),
        };
      }
      return chunk.parentKey === next.key ? { ...chunk, parentKey: key } : chunk;
    }),
    relations: uniqueRelations(tree.relations.map((relation) => ({
      ...relation,
      sourceKey: rename(relation.sourceKey),
      targetKey: rename(relation.targetKey),
    }))),
  };
}

/** 자기 자신을 가리키거나 겹치는 연결을 뺀다. BE가 받지 않는다. */
export function uniqueRelations(relations: ChunkRelation[]): ChunkRelation[] {
  return uniqueBy(relations.filter(({ sourceKey, targetKey }) => sourceKey !== targetKey),
    ({ sourceKey, targetKey, relationType }) => `${sourceKey}:${targetKey}:${relationType}`);
}

function uniqueBy<T>(items: T[], toKey: (item: T) => string): T[] {
  return [...new Map(items.map((item) => [toKey(item), item])).values()];
}
