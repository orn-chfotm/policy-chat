import 'server-only';
import { serverGet } from '@/shared/api/server';
import type { Board } from '../types/board.types';

export const getBoards = () => serverGet<Board[]>('/api/boards');
