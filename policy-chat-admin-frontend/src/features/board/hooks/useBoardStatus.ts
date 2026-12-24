'use client';

import { useRouter } from 'next/navigation';
import { useRequest } from '@/shared/hooks/useRequest';
import { changeBoardStatus } from '../api/board.api';
import type { Board } from '../types/board.types';

/** 게시판의 사용 여부를 반대로 바꾼다. */
export function useBoardStatus({ id, status }: Board) {
  const router = useRouter();
  const { run, isPending } = useRequest();
  const onToggle = () =>
    run(async () => {
      await changeBoardStatus(id, status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
      router.refresh();
    });
  return { onToggle, isPending };
}
