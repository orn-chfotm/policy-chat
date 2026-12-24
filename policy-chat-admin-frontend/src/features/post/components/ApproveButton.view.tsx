'use client';

import { CheckCheck } from 'lucide-react';
import { useState } from 'react';
import { Button } from '@/shared/ui/button';
import { ConfirmDialogView } from '@/shared/ui/ConfirmDialog.view';
import { useApprovePost } from '../hooks/useApprovePost';

interface Props {
  postId: number;
  /** 편집기가 마지막으로 받은 수정 시각 */
  updatedAt: string;
  disabled: boolean;
  /** 다른 곳에서 먼저 수정해 승인하지 못했을 때 부른다 */
  onConflict: () => void;
}

/** 글 전체를 승인한다. 승인하면 고칠 수 없으므로 먼저 확인을 받는다. */
export function ApproveButtonView({ postId, updatedAt, disabled, onConflict }: Props) {
  const { onApprove, isPending } = useApprovePost(postId, onConflict);
  // 확인하는 동안 새 내용이 들어와도 보지 못한 내용은 승인하지 않도록, 대화상자를 연 시점의 수정 시각을 잡아 둔다
  const [approvingAt, setApprovingAt] = useState<string | null>(null);
  return (
    <>
      <Button disabled={disabled || isPending} onClick={() => setApprovingAt(updatedAt)}>
        <CheckCheck />
        승인
      </Button>
      <ConfirmDialogView
        open={approvingAt !== null}
        title="게시글을 승인할까요?"
        description="승인하면 제목, 파일, 청크를 더 고칠 수 없습니다. 고치려면 글을 복제해야 합니다."
        confirmLabel="승인"
        onConfirm={() => {
          if (approvingAt !== null) {
            void onApprove(approvingAt);
          }
          setApprovingAt(null);
        }}
        onCancel={() => setApprovingAt(null)}
      />
    </>
  );
}
