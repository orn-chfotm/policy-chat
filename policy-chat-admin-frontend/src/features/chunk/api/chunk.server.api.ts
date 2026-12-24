import 'server-only';
import { serverGet } from '@/shared/api/server';
import type { ChunkTreeResponse } from '../types/chunk.types';

export const getChunkTree = (postId: number) => serverGet<ChunkTreeResponse>(`/api/posts/${postId}/chunks`);
