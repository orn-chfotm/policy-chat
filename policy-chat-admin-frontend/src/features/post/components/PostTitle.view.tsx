'use client';

import { Pencil } from 'lucide-react';
import { useState } from 'react';
import { useTextForm } from '@/shared/hooks/useTextForm';
import { Button } from '@/shared/ui/button';
import { Input } from '@/shared/ui/input';
import { renamePost } from '../api/post.api';
import { validatePostTitle } from '../schemas/postForm.schema';
import type { Post } from '../types/post.types';

interface Props {
  post: Post;
  /** 편집기가 마지막으로 받은 수정 시각 */
  updatedAt: string;
  onRenamed: (updatedAt: string) => void;
}

/** 편집 화면의 제목. 작성 중인 글이면 그 자리에서 고친다. */
export function PostTitleView({ post, updatedAt, onRenamed }: Props) {
  const [isEditing, setIsEditing] = useState(false);
  if (isEditing) {
    return (
      <PostTitleFormView
        post={post}
        updatedAt={updatedAt}
        onRenamed={(next) => {
          onRenamed(next);
          setIsEditing(false);
        }}
        onCancel={() => setIsEditing(false)}
      />
    );
  }
  return (
    <div className="flex min-w-0 items-center gap-1">
      <h1 className="truncate text-lg font-bold">에디터 검수: {post.title}</h1>
      {post.status === 'DRAFT' && (
        <Button variant="ghost" size="icon-sm" aria-label="제목 수정" onClick={() => setIsEditing(true)}>
          <Pencil />
        </Button>
      )}
    </div>
  );
}

function PostTitleFormView({ post, updatedAt, onRenamed, onCancel }: Props & { onCancel: () => void }) {
  const { value, setValue, error, isPending, onFormSubmit } = useTextForm({
    name: 'title',
    initial: post.title,
    validate: validatePostTitle,
    onSubmit: async (title) => onRenamed((await renamePost(post.id, title, updatedAt)).updatedAt),
  });
  return (
    <form onSubmit={onFormSubmit} noValidate className="flex flex-wrap items-center gap-2">
      <Input
        autoFocus
        name="title"
        aria-label="게시글 제목"
        aria-invalid={error !== null}
        value={value}
        onChange={(event) => setValue(event.target.value)}
        className="h-8 w-96"
      />
      <Button type="submit" size="sm" disabled={isPending}>저장</Button>
      <Button type="button" size="sm" variant="outline" onClick={onCancel}>취소</Button>
      {error !== null && <p className="text-sm text-destructive">{error}</p>}
    </form>
  );
}
