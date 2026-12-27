'use client';

import { useRouter } from 'next/navigation';
import { toFailResponse } from '@/shared/api/client';
import { handleRequestError } from '@/shared/api/handleRequestError';
import { useRequest } from '@/shared/hooks/useRequest';
import { notify } from '@/shared/lib/notify';
import { deletePost } from '../api/post.api';

/** 삭제할 수 없다고 BE가 알려 주는 코드. 응답의 message를 그대로 알린다 */
const NOT_DELETABLE_CODES = new Set([
  'POST_DELETE_FAILED',
  'POST_PUBLISHED_NOT_DELETABLE',
  'POST_INDEXING_IN_PROGRESS',
  'POST_PARSING_IN_PROGRESS',
]);

/**
 * 글을 지우고 성공을 알린다. 목록이면 다시 그리고, 편집 화면이면 게시판 목록으로 이동한다.
 * 이동은 replace라 뒤로 가기로 지운 글의 화면이 열리지 않는다.
 * @returns onDelete는 끝나면(성공이든 실패든) resolve한다
 */
export function useDeletePost(post: { id: number; boardId: number; title: string }, leaveToBoard: boolean) {
  const router = useRouter();
  const { run, isPending } = useRequest();
  const onDelete = () =>
    run(
      async () => {
        await deletePost(post.id);
        notify(`'${post.title}' 글을 삭제했습니다.`);
        if (leaveToBoard) {
          router.replace(`/boards/${post.boardId}`);
        } else {
          router.refresh();
        }
      },
      (error) => {
        const fail = toFailResponse(error);
        if (fail && NOT_DELETABLE_CODES.has(fail.code)) {
          notify(fail.message, 'error');
        } else {
          handleRequestError(error);
        }
      },
    );
  return { onDelete, isPending };
}
