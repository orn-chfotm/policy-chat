import Link from 'next/link';
import { formatDateTime } from '@/shared/lib/formatDateTime';
import { TagView } from '@/shared/ui/Tag.view';
import type { Board } from '../types/board.types';
import { BoardStatusButtonView } from './BoardStatusButton.view';

export function BoardListView({ boards }: { boards: Board[] }) {
  if (boards.length === 0) {
    return <p className="rounded-lg border bg-card p-10 text-center text-sm text-muted-foreground">게시판이 없습니다. 먼저 게시판을 만들어주세요.</p>;
  }
  return (
    <ul className="divide-y rounded-lg border bg-card">
      {boards.map((board) => (
        <li key={board.id} className="flex items-center gap-3 px-5 py-4">
          <Link href={`/boards/${board.id}`} className="min-w-0 flex-1 truncate font-medium hover:text-primary hover:underline">
            {board.name}
          </Link>
          {board.activePostId !== null && <TagView tone="blue">발행 글 있음</TagView>}
          <TagView tone={board.status === 'ACTIVE' ? 'green' : 'gray'}>{board.status === 'ACTIVE' ? '사용 중' : '사용 중지'}</TagView>
          <time className="hidden text-xs text-muted-foreground md:block" dateTime={board.createdAt}>{formatDateTime(board.createdAt)}</time>
          <BoardStatusButtonView board={board} />
        </li>
      ))}
    </ul>
  );
}
