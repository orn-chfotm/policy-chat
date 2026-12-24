'use client';

import { Button } from '@/shared/ui/button';
import { useBoardStatus } from '../hooks/useBoardStatus';
import type { Board } from '../types/board.types';

export function BoardStatusButtonView({ board }: { board: Board }) {
  const { onToggle, isPending } = useBoardStatus(board);
  const action = board.status === 'ACTIVE' ? '사용 중지' : '다시 사용';
  return (
    <Button variant="outline" size="sm" disabled={isPending} onClick={onToggle} aria-label={`${board.name} ${action}`}>
      {action}
    </Button>
  );
}
