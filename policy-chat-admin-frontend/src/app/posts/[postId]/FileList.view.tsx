'use client';

import { FileUp, RotateCcw, Trash2 } from 'lucide-react';
import { useRef, useState } from 'react';
import { ParseJobStatusView } from '@/features/job/components/ParseJobStatus.view';
import type { useParseJobs } from '@/features/job/hooks/useParseJobs';
import { isInProgress } from '@/features/job/types/job.types';
import { usePostFiles } from '@/features/post/hooks/usePostFiles';
import type { PostFile } from '@/features/post/types/post.types';
import { cn } from '@/shared/lib/cn';
import { Button } from '@/shared/ui/button';
import { ConfirmDialogView } from '@/shared/ui/ConfirmDialog.view';

interface Props {
  postId: number;
  files: PostFile[];
  parseJobs: ReturnType<typeof useParseJobs>;
  isReadOnly: boolean;
  selectedFileId: number | null;
  onSelect: (fileId: number) => void;
}

/** 올린 파일과 텍스트 추출 상태. 볼 파일을 고르고, 올리고, 지우고, 실패한 추출을 다시 한다. */
export function FileListView({ postId, files, parseJobs, isReadOnly, selectedFileId, onSelect }: Props) {
  const { jobs, refetch, onRetry, isRetrying } = parseJobs;
  const { onUpload, onRemove, isPending } = usePostFiles(postId, files.length, () => void refetch());
  const inputRef = useRef<HTMLInputElement>(null);
  const [removing, setRemoving] = useState<PostFile | null>(null);
  const jobByFile = new Map(jobs.map((job) => [job.fileId, job]));

  return (
    <div className="border-b px-4 py-3">
      <div className="flex items-center gap-2">
        <h2 className="font-semibold">문서 원본 프리뷰 (PDF)</h2>
        {!isReadOnly && (
          <>
            <input
              ref={inputRef}
              type="file"
              accept="application/pdf,.pdf"
              multiple
              hidden
              aria-label="PDF 파일 선택"
              onChange={(event) => {
                onUpload([...(event.target.files ?? [])]);
                event.target.value = '';
              }}
            />
            <Button variant="outline" size="sm" className="ml-auto" disabled={isPending} onClick={() => inputRef.current?.click()}>
              <FileUp />
              {isPending ? '처리 중...' : 'PDF 추가'}
            </Button>
          </>
        )}
      </div>
      {files.length > 0 && (
        <ul className="mt-2 max-h-32 space-y-1 overflow-y-auto">
          {files.map((file) => {
            const job = jobByFile.get(file.id);
            return (
              <li key={file.id} className={cn('rounded-md px-2 py-1 text-sm', file.id === selectedFileId && 'bg-accent')}>
                <div className="flex items-center gap-2">
                  <button type="button" aria-pressed={file.id === selectedFileId} onClick={() => onSelect(file.id)} className="min-w-0 flex-1 truncate text-left hover:underline">
                    {file.originalName}
                  </button>
                  {job && <ParseJobStatusView state={job.state} />}
                  {!isReadOnly && job?.state === 'FAILED' && (
                    <Button variant="ghost" size="xs" disabled={isRetrying} onClick={() => void onRetry(job.jobId)}>
                      <RotateCcw />
                      재시도
                    </Button>
                  )}
                  {!isReadOnly && (
                    <Button
                      variant="ghost"
                      size="icon-xs"
                      aria-label={`${file.originalName} 삭제`}
                      disabled={isPending || (job !== undefined && isInProgress(job))}
                      onClick={() => setRemoving(file)}
                    >
                      <Trash2 />
                    </Button>
                  )}
                </div>
                {job?.state === 'FAILED' && <p className="mt-0.5 text-xs text-destructive">{job.error}</p>}
              </li>
            );
          })}
        </ul>
      )}
      <ConfirmDialogView
        open={removing !== null}
        title="파일을 삭제할까요?"
        description={`"${removing?.originalName ?? ''}"을 이 게시글에서 지웁니다. 이 파일에서 만든 청크가 남아 있으면 지울 수 없습니다.`}
        confirmLabel="삭제"
        isDestructive
        onConfirm={() => {
          if (removing) {
            void onRemove(removing.id);
          }
          setRemoving(null);
        }}
        onCancel={() => setRemoving(null)}
      />
    </div>
  );
}
