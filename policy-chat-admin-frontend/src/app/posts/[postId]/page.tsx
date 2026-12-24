import { getBoards } from '@/features/board/api/board.server.api';
import { getChunkTree } from '@/features/chunk/api/chunk.server.api';
import { toChunkTree } from '@/features/chunk/lib/chunkTree';
import { getIndexingJobs, getParseJobs }from '@/features/job/api/job.server.api';
import { getPost } from '@/features/post/api/post.server.api';
import { unwrap } from '@/shared/api/unwrap';
import { PostEditorView } from './PostEditor.view';

export default async function PostPage({ params }: { params: Promise<{ postId: string }> }) {
  const postId = Number((await params).postId);
  const [boards, detail, tree, jobs, indexingJobs] = await Promise.all([
    getBoards(), getPost(postId), getChunkTree(postId), getParseJobs(postId), getIndexingJobs(postId),
  ]);
  const { post, files } = unwrap(detail);
  return (
    <PostEditorView
      key={postId}
      boardName={unwrap(boards).find(({ id }) => id === post.boardId)?.name ?? ''}
      post={post}
      files={files}
      serverTree={toChunkTree(unwrap(tree))}
      initialJobs={unwrap(jobs)}
      initialIndexingJob={unwrap(indexingJobs)[0] ?? null}
    />
  );
}
