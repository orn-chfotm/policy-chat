'use client';

import { useRouter } from 'next/navigation';
import { useRequest } from '@/shared/hooks/useRequest';
import { copyPost } from '../api/post.api';

/** 글 전체를 새 작성 중 글로 복제하고 그 편집 화면으로 간다. */
export function useCopyPost(postId: number) {
  const router = useRouter();
  const { run, isPending } = useRequest();
  const onCopy = () =>
    run(async () => {
      router.push(`/posts/${await copyPost(postId)}`);
    });
  return { onCopy, isPending };
}
