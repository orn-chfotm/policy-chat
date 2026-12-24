export type PostStatus = 'DRAFT' | 'APPROVED' | 'PUBLISHED' | 'ARCHIVED';

export interface Post {
  id: number;
  boardId: number;
  sourcePostId: number | null;
  title: string;
  status: PostStatus;
  approvedAt: string | null;
  publishedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface PostFile {
  id: number;
  originalName: string;
  /** 텍스트 추출이 끝나기 전에는 null */
  pageCount: number | null;
}

export interface PostList {
  activePostId: number | null;
  posts: Post[];
}

export interface PostDetail {
  post: Post;
  files: PostFile[];
}
