'use client';

import { useRouter } from 'next/navigation';
import { useRequest } from '@/shared/hooks/useRequest';
import { notify } from '@/shared/lib/notify';
import { approvePost } from '../api/post.api';

export function useApprovePost(postId: number) {
  const router = useRouter();
  const { run, isPending } = useRequest();
  const onApprove = (updatedAt: string) =>
    run(async () => {
      await approvePost(postId, updatedAt);
      notify('게시글을 승인했습니다.');
      router.refresh();
    });
  return { onApprove, isPending };
}
