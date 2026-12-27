'use client';

import type { Post } from '../types/post.types';

interface Props {
  post: Pick<Post, 'id' | 'boardId' | 'title' | 'status'>;
  /** true면 지운 뒤 그 글의 게시판 목록으로 이동한다(편집 화면). false면 목록을 다시 그린다 */
  leaveToBoard?: boolean;
}

/** 게시글 삭제 버튼과 확인창. */
export function PostDeleteButtonView(_props: Props) {
  return null;
}
