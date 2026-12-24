'use client';

import { useRouter } from 'next/navigation';
import { toFailResponse } from '@/shared/api/client';
import { handleRequestError } from '@/shared/api/handleRequestError';
import { useRequest } from '@/shared/hooks/useRequest';
import { notify } from '@/shared/lib/notify';
import { approvePost } from '../api/post.api';

/** @param onConflict 다른 곳에서 먼저 수정해 승인하지 못했을 때 부른다 */
export function useApprovePost(postId: number, onConflict: () => void) {
  const router = useRouter();
  const { run, isPending } = useRequest();
  const onApprove = (updatedAt: string) =>
    run(
      async () => {
        await approvePost(postId, updatedAt);
        notify('게시글을 승인했습니다.');
        router.refresh();
      },
      (error) => {
        if (toFailResponse(error)?.code === 'POST_EDIT_CONFLICT') {
          onConflict();
        } else {
          handleRequestError(error);
        }
      },
    );
  return { onApprove, isPending };
}
