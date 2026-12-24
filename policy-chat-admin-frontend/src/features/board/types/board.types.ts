export type BoardStatus = 'ACTIVE' | 'INACTIVE';

export interface Board {
  id: number;
  name: string;
  status: BoardStatus;
  activePostId: number | null;
  createdAt: string;
}
