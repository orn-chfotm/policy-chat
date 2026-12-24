import 'server-only';
import { serverGet } from '@/shared/api/server';
import type { PostDetail, PostList } from '../types/post.types';

export const getPosts = (boardId: number) => serverGet<PostList>(`/api/boards/${boardId}/posts`);

export const getPost = (postId: number) => serverGet<PostDetail>(`/api/posts/${postId}`);
