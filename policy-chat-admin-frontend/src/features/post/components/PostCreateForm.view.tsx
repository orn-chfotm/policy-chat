'use client';

import { useRouter } from 'next/navigation';
import { InlineCreateFormView } from '@/shared/ui/InlineCreateForm.view';
import { createPost } from '../api/post.api';
import { validatePostTitle } from '../schemas/postForm.schema';

/** 빈 글을 만들고 바로 편집 화면으로 간다. */
export function PostCreateFormView({ boardId }: { boardId: number }) {
  const router = useRouter();
  return (
    <InlineCreateFormView
      name="title"
      label="새 게시글 제목"
      submitLabel="게시글 추가"
      validate={validatePostTitle}
      onSubmit={async (title) => {
        router.push(`/posts/${(await createPost(boardId, title)).id}`);
      }}
    />
  );
}
