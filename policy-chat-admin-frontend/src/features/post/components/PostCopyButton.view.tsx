'use client';

import { Copy } from 'lucide-react';
import { useState } from 'react';
import { Button } from '@/shared/ui/button';
import { ConfirmDialogView } from '@/shared/ui/ConfirmDialog.view';
import { useCopyPost } from '../hooks/useCopyPost';

export function PostCopyButtonView({ postId, title }: { postId: number; title: string }) {
  const [isOpen, setIsOpen] = useState(false);
  const { onCopy, isPending } = useCopyPost(postId);
  const onConfirm = async () => {
    await onCopy();
    setIsOpen(false);
  };
  return (
    <>
      <Button variant="outline" size="sm" disabled={isPending} onClick={() => setIsOpen(true)} aria-label={`${title} 복제`}>
        <Copy />
        복제
      </Button>
      <ConfirmDialogView
        open={isOpen}
        title={`'${title}' 글을 새 게시글로 복제할까요?`}
        description="제목, 파일, 청크를 그대로 가진 작성 중 글을 만들고 편집 화면으로 이동합니다. 원본 글은 바뀌지 않습니다."
        confirmLabel="복제"
        isPending={isPending}
        onConfirm={onConfirm}
        onCancel={() => setIsOpen(false)}
      />
    </>
  );
}
