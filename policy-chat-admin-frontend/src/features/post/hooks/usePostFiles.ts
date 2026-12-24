'use client';

import { useRouter } from 'next/navigation';
import { useRequest } from '@/shared/hooks/useRequest';
import { notify } from '@/shared/lib/notify';
import { removeFile, uploadFiles } from '../api/post.api';
import { validateFiles } from '../schemas/postForm.schema';

/** 파일을 올리고 지운다. 추출 작업 목록이 바뀌므로 끝나면 onChanged를 부른다. */
export function usePostFiles(postId: number, fileCount: number, onChanged: () => void) {
  const router = useRouter();
  const { run, isPending } = useRequest();

  const onUpload = (files: File[]) => {
    const invalid = files.length === 0 ? null : validateFiles(files, fileCount);
    if (invalid !== null) {
      notify(invalid, 'error');
    }
    if (files.length === 0 || invalid !== null) {
      return;
    }
    void run(async () => {
      await uploadFiles(postId, files);
      onChanged();
      router.refresh();
    });
  };

  const onRemove = (fileId: number) =>
    run(async () => {
      await removeFile(postId, fileId);
      onChanged();
      router.refresh();
    });

  return { onUpload, onRemove, isPending };
}
