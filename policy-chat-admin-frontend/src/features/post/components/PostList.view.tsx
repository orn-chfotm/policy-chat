import Link from 'next/link';
import { formatDateTime } from '@/shared/lib/formatDateTime';
import type { Post } from '../types/post.types';
import { PostCopyButtonView } from './PostCopyButton.view';
import { PostDeleteButtonView } from './PostDeleteButton.view';
import { PostStatusTagView } from './PostStatusTag.view';

interface Props {
  posts: Post[];
  emptyMessage: string;
  /** 여러 게시판의 글을 함께 보일 때 넘긴다 */
  boardNames?: Map<number, string>;
}

export function PostListView({ posts, emptyMessage, boardNames }: Props) {
  if (posts.length === 0) {
    return <p className="rounded-lg border bg-card p-10 text-center text-sm text-muted-foreground">{emptyMessage}</p>;
  }
  return (
    <ul className="divide-y rounded-lg border bg-card">
      {posts.map((post) => (
        <li key={post.id} className="flex items-center gap-3 px-5 py-4">
          <PostStatusTagView status={post.status} />
          <div className="min-w-0 flex-1">
            <Link href={`/posts/${post.id}`} className="block truncate font-medium hover:text-primary hover:underline">{post.title}</Link>
            {boardNames && <span className="text-xs text-muted-foreground">{boardNames.get(post.boardId)}</span>}
          </div>
          <span className="hidden text-xs text-muted-foreground md:block">
            {post.approvedAt === null ? `수정 ${formatDateTime(post.updatedAt)}` : `승인 ${formatDateTime(post.approvedAt)}`}
          </span>
          <div className="flex items-center gap-2">
            <PostCopyButtonView postId={post.id} title={post.title} />
            <PostDeleteButtonView post={post} />
          </div>
        </li>
      ))}
    </ul>
  );
}
