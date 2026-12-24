'use client';

import { Copy } from 'lucide-react';
import { Button } from '@/shared/ui/button';
import { useCopyPost } from '../hooks/useCopyPost';

export function PostCopyButtonView({ postId, title }: { postId: number; title: string }) {
  const { onCopy, isPending } = useCopyPost(postId);
  return (
    <Button variant="outline" size="sm" disabled={isPending} onClick={onCopy} aria-label={`${title} 복제`}>
      <Copy />
      복제
    </Button>
  );
}
