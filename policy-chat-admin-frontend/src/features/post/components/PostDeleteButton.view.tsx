'use client';

import { Trash2 } from 'lucide-react';
import { useId, useState } from 'react';
import { cn } from '@/shared/lib/cn';
import { Button } from '@/shared/ui/button';
import { ConfirmDialogView } from '@/shared/ui/ConfirmDialog.view';
import { useDeletePost } from '../hooks/useDeletePost';
import type { Post } from '../types/post.types';

interface Props {
  post: Pick<Post, 'id' | 'boardId' | 'title' | 'status'>;
  /** true면 지운 뒤 그 글의 게시판 목록으로 이동한다(편집 화면). false면 목록을 다시 그린다 */
  leaveToBoard?: boolean;
}

const PUBLISHED_NOTICE = '발행 중인 글은 삭제할 수 없습니다';
const DESTRUCTIVE_STYLE = 'border-destructive/40 text-destructive hover:bg-destructive/10 hover:text-destructive';

/** 게시글 삭제 버튼과 확인창. 발행 중인 글은 비활성이고 안내를 보인다. */
export function PostDeleteButtonView({ post, leaveToBoard = false }: Props) {
  const [isOpen, setIsOpen] = useState(false);
  const { onDelete, isPending } = useDeletePost(post, leaveToBoard);
  const noticeId = useId();
  const isPublished = post.status === 'PUBLISHED';

  const onConfirm = async () => {
    await onDelete();
    setIsOpen(false);
  };

  return (
    <>
      <Button
        variant="outline"
        size="sm"
        aria-label={`${post.title} 삭제`}
        aria-disabled={isPublished || undefined}
        aria-describedby={isPublished ? noticeId : undefined}
        title={isPublished ? PUBLISHED_NOTICE : undefined}
        disabled={isPending}
        className={cn(DESTRUCTIVE_STYLE, isPublished && 'cursor-not-allowed opacity-50 hover:bg-background')}
        onClick={() => {
          if (!isPublished) {
            setIsOpen(true);
          }
        }}
      >
        <Trash2 />
        삭제
      </Button>
      {isPublished && <span id={noticeId} className="sr-only">{PUBLISHED_NOTICE}</span>}
      <ConfirmDialogView
        open={isOpen}
        title={`'${post.title}' 글을 삭제할까요?`}
        description={`청크, 파일, 발행 기록을 모두 지우며 되돌릴 수 없습니다.${
          post.status === 'ARCHIVED' ? ' 이 글로 다시 발행할 수 없게 됩니다.' : ''
        }`}
        confirmLabel="삭제"
        isDestructive
        isPending={isPending}
        onConfirm={onConfirm}
        onCancel={() => setIsOpen(false)}
      />
    </>
  );
}
