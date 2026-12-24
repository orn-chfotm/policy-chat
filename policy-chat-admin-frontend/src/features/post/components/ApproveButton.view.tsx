'use client';

import { CheckCheck } from 'lucide-react';
import { useState } from 'react';
import { Button } from '@/shared/ui/button';
import { ConfirmDialogView } from '@/shared/ui/ConfirmDialog.view';
import { useApprovePost } from '../hooks/useApprovePost';

/** 글 전체를 승인한다. 승인하면 고칠 수 없으므로 먼저 확인을 받는다. */
export function ApproveButtonView({ postId, disabled }: { postId: number; disabled: boolean }) {
  const { onApprove, isPending } = useApprovePost(postId);
  const [isOpen, setIsOpen] = useState(false);
  return (
    <>
      <Button disabled={disabled || isPending} onClick={() => setIsOpen(true)}>
        <CheckCheck />
        승인
      </Button>
      <ConfirmDialogView
        open={isOpen}
        title="게시글을 승인할까요?"
        description="승인하면 제목, 파일, 청크를 더 고칠 수 없습니다. 고치려면 글을 복제해야 합니다."
        confirmLabel="승인"
        onConfirm={() => {
          setIsOpen(false);
          void onApprove();
        }}
        onCancel={() => setIsOpen(false)}
      />
    </>
  );
}
