import { client } from '@/shared/api/client';
import type { SuccessResponse } from '@/shared/api/response.types';
import type { Board, BoardStatus } from '../types/board.types';

export async function createBoard(name: string) {
  return (await client.post<SuccessResponse<Board>>('/boards', { name })).data.data;
}

export async function changeBoardStatus(boardId: number, status: BoardStatus) {
  return (await client.patch<SuccessResponse<Board>>(`/boards/${boardId}`, { status })).data.data;
}
