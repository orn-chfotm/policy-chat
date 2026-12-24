import { client } from '@/shared/api/client';
import type { SuccessResponse } from '@/shared/api/response.types';
import type { Post } from '../types/post.types';

export async function createPost(boardId: number, title: string) {
  return (await client.post<SuccessResponse<Post>>(`/boards/${boardId}/posts`, { title })).data.data;
}

/** 조회한 뒤에 글이 바뀌었으면 409다. 다음 저장에는 응답의 updatedAt을 쓴다. */
export async function renamePost(postId: number, title: string, updatedAt: string) {
  return (await client.patch<SuccessResponse<Post>>(`/posts/${postId}`, { title, updatedAt })).data.data;
}

/** 새 게시글의 id를 돌려준다. */
export async function copyPost(postId: number) {
  return (await client.post<SuccessResponse<{ postId: number }>>(`/posts/${postId}/copy`)).data.data.postId;
}

/** updatedAt은 관리자가 검수한 내용의 수정 시각이다. 그 뒤에 글이 바뀌었으면 409다. */
export async function approvePost(postId: number, updatedAt: string) {
  return (await client.post<SuccessResponse<Post>>(`/posts/${postId}/approve`, { updatedAt })).data.data;
}

export async function uploadFiles(postId: number, files: File[]) {
  const form = new FormData();
  files.forEach((file) => form.append('files', file));
  await client.post(`/posts/${postId}/files`, form);
}

export async function removeFile(postId: number, fileId: number) {
  await client.delete(`/posts/${postId}/files/${fileId}`);
}

export async function publishPost<T>(postId: number, idempotencyKey: string): Promise<T> {
  throw new Error(`미구현 ${postId} ${idempotencyKey}`);
}
