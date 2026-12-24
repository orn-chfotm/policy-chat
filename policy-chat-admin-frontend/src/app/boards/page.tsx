import { getBoards } from '@/features/board/api/board.server.api';
import { BoardCreateFormView } from '@/features/board/components/BoardCreateForm.view';
import { BoardListView } from '@/features/board/components/BoardList.view';
import { unwrap } from '@/shared/api/unwrap';
import { PageFrameView } from '../PageFrame.view';

export default async function BoardsPage() {
  const boards = unwrap(await getBoards());
  return (
    <PageFrameView title="문서 관리" description="규정 종류별 게시판을 만들고 게시글을 관리합니다.">
      <BoardCreateFormView />
      <BoardListView boards={boards} />
    </PageFrameView>
  );
}
