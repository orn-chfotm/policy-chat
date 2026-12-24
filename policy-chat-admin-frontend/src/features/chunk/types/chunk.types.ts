import type { TagTone } from '@/shared/ui/Tag.view';

export type ChunkType = 'GROUP' | 'CONTENT' | 'COMMON_RULE' | 'EXCEPTION' | 'TABLE';
export type RelationType = 'COMMON' | 'EXCEPTION' | 'REFERENCE';

export interface ChunkSource {
  fileId: number;
  pageStart: number;
  pageEnd: number;
}

/** BE의 청크 하나. */
export interface ChunkResponse {
  id: number;
  parentId: number | null;
  type: ChunkType;
  title: string;
  content: string;
  clauseNo: string | null;
  effectiveFrom: string | null;
  effectiveTo: string | null;
  sources: { sourceKind: 'PDF' | 'MANUAL'; fileId: number | null; pageStart: number | null; pageEnd: number | null }[];
}

/** 청크 조회·저장 응답. 부모 다음에 그 자식이 온다. */
export interface ChunkTreeResponse {
  updatedAt: string;
  chunks: ChunkResponse[];
  relations: { sourceChunkId: number; targetChunkId: number; relationType: RelationType }[];
}

/** 화면에서 고치는 값. 입력창에 맞춰 빈 값은 빈 문자열이다. */
export interface ChunkValues {
  type: ChunkType;
  title: string;
  content: string;
  clauseNo: string;
  effectiveFrom: string;
  effectiveTo: string;
}

/** 편집기의 청크. 기존 청크의 key는 id 문자열이고 새 청크는 임시 값이다. */
export interface ChunkNode extends ChunkValues {
  key: string;
  id: number | null;
  parentKey: string | null;
  /** 직접 입력한 청크는 비어 있다 */
  sources: ChunkSource[];
}

export interface ChunkRelation {
  sourceKey: string;
  targetKey: string;
  relationType: RelationType;
}

/** 편집기가 다루는 트리 전체. chunks는 부모 다음에 그 자식이 오는 순서다. */
export interface ChunkTree {
  updatedAt: string;
  chunks: ChunkNode[];
  relations: ChunkRelation[];
}

export const CHUNK_TYPES: Record<ChunkType, { label: string; tone: TagTone }> = {
  GROUP: { label: '그룹', tone: 'gray' },
  CONTENT: { label: '본문', tone: 'blue' },
  TABLE: { label: '표', tone: 'green' },
  COMMON_RULE: { label: '공통', tone: 'orange' },
  EXCEPTION: { label: '예외', tone: 'red' },
};

export const RELATION_TYPES: Record<RelationType, { label: string; tone: TagTone }> = {
  COMMON: { label: '공통', tone: 'orange' },
  EXCEPTION: { label: '예외', tone: 'red' },
  REFERENCE: { label: '참조', tone: 'blue' },
};
