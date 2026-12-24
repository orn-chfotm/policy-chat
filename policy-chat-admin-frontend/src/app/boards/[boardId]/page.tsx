import Link from 'next/link';
import { notFound } from 'next/navigation';
import { getBoards } from '@/features/board/api/board.server.api';
import { getPosts } from '@/features/post/api/post.server.api';
import { PostCreateFormView } from '@/features/post/components/PostCreateForm.view';
import { PostListView } from '@/features/post/components/PostList.view';
import { unwrap } from '@/shared/api/unwrap';
import { PageFrameView } from '../../PageFrame.view';

export default async function BoardPage({ params }: { params: Promise<{ boardId: string }> }) {
  const boardId = Number((await params).boardId);
  const [boards, posts] = await Promise.all([getBoards(), getPosts(boardId)]);
  const board = unwrap(boards).find(({ id }) => id === boardId);
  if (!board) {
    notFound();
  }
  return (
    <PageFrameView
      title={<><Link href="/boards" className="font-normal text-muted-foreground hover:underline">문서 관리</Link> / {board.name}</>}
      description="게시글을 만들어 PDF를 올리거나, 기존 글을 복제해 새 버전을 작성합니다."
    >
      <PostCreateFormView boardId={boardId} />
      <PostListView posts={unwrap(posts).posts} emptyMessage="게시글이 없습니다. 제목을 입력해 첫 글을 만들어주세요." />
    </PageFrameView>
  );
}
