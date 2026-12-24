import { client } from '@/shared/api/client';
import type { SuccessResponse } from '@/shared/api/response.types';
import { toChunkTree, toUpdateRequest } from '../lib/chunkTree';
import type { ChunkTree, ChunkTreeResponse } from '../types/chunk.types';

/** 트리 전체를 저장한다. 보내지 않은 청크와 연결은 지워진다. */
export async function saveChunkTree(postId: number, tree: ChunkTree) {
  const response = await client.put<SuccessResponse<ChunkTreeResponse>>(`/posts/${postId}/chunks`, toUpdateRequest(tree));
  return toChunkTree(response.data.data);
}
