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

/** 색인 Job을 만든다. 같은 시도를 다시 보낼 때는 같은 idempotencyKey를 쓴다. Job 타입은 job 도메인의 것이라 부르는 쪽이 정한다. */
export async function publishPost<T>(postId: number, idempotencyKey: string) {
  const headers = { 'Idempotency-Key': idempotencyKey };
  return (await client.post<SuccessResponse<T>>(`/posts/${postId}/publish`, undefined, { headers })).data.data;
}

/** 글과 딸린 청크·파일·발행 기록을 모두 지운다. 발행 중이거나 색인·추출이 진행 중이면 409다. */
export async function deletePost(postId: number) {
  await client.delete(`/posts/${postId}`);
}
