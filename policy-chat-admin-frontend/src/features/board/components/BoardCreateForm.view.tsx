'use client';

import { useRouter } from 'next/navigation';
import { InlineCreateFormView } from '@/shared/ui/InlineCreateForm.view';
import { createBoard } from '../api/board.api';
import { validateBoardName } from '../schemas/boardForm.schema';

export function BoardCreateFormView() {
  const router = useRouter();
  return (
    <InlineCreateFormView
      name="name"
      label="새 게시판 이름"
      submitLabel="게시판 추가"
      validate={validateBoardName}
      onSubmit={async (name) => {
        await createBoard(name);
        router.refresh();
      }}
    />
  );
}
