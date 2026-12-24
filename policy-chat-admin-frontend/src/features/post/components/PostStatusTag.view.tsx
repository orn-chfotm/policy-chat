import { type TagTone, TagView } from '@/shared/ui/Tag.view';
import type { PostStatus } from '../types/post.types';

const STATUS: Record<PostStatus, { label: string; tone: TagTone }> = {
  DRAFT: { label: '작성 중', tone: 'yellow' },
  APPROVED: { label: '승인', tone: 'green' },
  PUBLISHED: { label: '발행', tone: 'blue' },
  ARCHIVED: { label: '과거', tone: 'gray' },
};

export function PostStatusTagView({ status }: { status: PostStatus }) {
  return <TagView tone={STATUS[status].tone}>{STATUS[status].label}</TagView>;
}
