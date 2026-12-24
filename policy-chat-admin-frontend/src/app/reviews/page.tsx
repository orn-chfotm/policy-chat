import { getBoards } from '@/features/board/api/board.server.api';
import { getPosts } from '@/features/post/api/post.server.api';
import { PostListView } from '@/features/post/components/PostList.view';
import { unwrap } from '@/shared/api/unwrap';
import { PageFrameView } from '../PageFrame.view';

/** 모든 게시판에서 아직 승인하지 않은 글을 모아 보인다. */
export default async function ReviewsPage() {
  const boards = unwrap(await getBoards());
  const lists = await Promise.all(boards.map(({ id }) => getPosts(id)));
  const drafts = lists
    .flatMap((list) => unwrap(list).posts)
    .filter(({ status }) => status === 'DRAFT')
    .sort((a, b) => Date.parse(b.updatedAt) - Date.parse(a.updatedAt));
  return (
    <PageFrameView title="에디터 검수" description="승인하지 않은 게시글입니다. 글을 골라 원본과 대조하며 청크를 고칩니다.">
      <PostListView posts={drafts} emptyMessage="검수할 게시글이 없습니다." boardNames={new Map(boards.map(({ id, name }) => [id, name]))} />
    </PageFrameView>
  );
}
