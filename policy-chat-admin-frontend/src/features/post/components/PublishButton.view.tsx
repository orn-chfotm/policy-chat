'use client';

import { Send } from 'lucide-react';
import { useState } from 'react';
import { Button } from '@/shared/ui/button';
import { ConfirmDialogView } from '@/shared/ui/ConfirmDialog.view';
import { usePublishPost } from '../hooks/usePublishPost';

interface Props<T> {
  postId: number;
  /** 발행 요청을 받아 만든 색인 Job을 넘긴다 */
  onStarted: (job: T) => void;
}

/** 승인된 글이나 과거 글을 발행한다. 검색 대상이 바뀌므로 먼저 확인을 받는다. */
export function PublishButtonView<T>({ postId, onStarted }: Props<T>) {
  const { onPublish, isPending } = usePublishPost(postId, onStarted);
  const [isAsking, setIsAsking] = useState(false);
  return (
    <>
      <Button disabled={isPending} onClick={() => setIsAsking(true)}>
        <Send />
        발행
      </Button>
      <ConfirmDialogView
        open={isAsking}
        title="게시글을 발행할까요?"
        description="발행이 끝나면 이 게시판의 답변은 이 글을 근거로 합니다. 지금 발행 중인 글은 과거 글이 됩니다."
        confirmLabel="발행"
        onConfirm={() => {
          setIsAsking(false);
          void onPublish();
        }}
        onCancel={() => setIsAsking(false)}
      />
    </>
  );
}
