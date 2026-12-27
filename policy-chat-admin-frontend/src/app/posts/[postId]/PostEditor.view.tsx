'use client';

import dynamic from 'next/dynamic';
import Link from 'next/link';
import { useState } from 'react';
import { ChunkEditorView } from '@/features/chunk/components/ChunkEditor.view';
import { EDIT_SCOPE, leaveOnBlur, PDF_SCOPE, useChunkEditor } from '@/features/chunk/hooks/useChunkEditor';
import type { ChunkTree } from '@/features/chunk/types/chunk.types';
import { IndexingJobStatusView } from '@/features/job/components/IndexingJobStatus.view';
import { useIndexingJob } from '@/features/job/hooks/useIndexingJob';
import { useParseJobs } from '@/features/job/hooks/useParseJobs';
import { type IndexingJob, isIndexing, type ParseJob } from '@/features/job/types/job.types';
import { ApproveButtonView } from '@/features/post/components/ApproveButton.view';
import { PostCopyButtonView } from '@/features/post/components/PostCopyButton.view';
import { PostDeleteButtonView } from '@/features/post/components/PostDeleteButton.view';
import { PostStatusTagView } from '@/features/post/components/PostStatusTag.view';
import { PostTitleView } from '@/features/post/components/PostTitle.view';
import { PublishButtonView } from '@/features/post/components/PublishButton.view';
import type { Post, PostFile } from '@/features/post/types/post.types';
import { TagView } from '@/shared/ui/Tag.view';
import { FileListView } from './FileList.view';

const PdfViewer = dynamic(() => import('@/features/chunk/components/PdfViewer.view'), { ssr: false });

interface Props {
  boardName: string;
  post: Post;
  files: PostFile[];
  serverTree: ChunkTree;
  initialJobs: ParseJob[];
  initialIndexingJob: IndexingJob | null;
}

/** 게시글 하나를 검수하는 화면. 왼쪽에 원본, 오른쪽에 청크 카드를 둔다. */
export function PostEditorView({ boardName, post, files, serverTree, initialJobs, initialIndexingJob }: Props) {
  const isReadOnly = post.status !== 'DRAFT';
  const editor = useChunkEditor(post.id, serverTree, isReadOnly);
  const parseJobs = useParseJobs(post.id, initialJobs);
  const indexing = useIndexingJob(post.id, initialIndexingJob, { boardName, title: post.title });
  // 성공한 Job은 보이지 않고 글 상태를 따른다. 실패하면 발행 대신 재시도를 둔다
  const shownJob = indexing.job && indexing.job.state !== 'SUCCESS' ? indexing.job : null;
  const canPublish = (post.status === 'APPROVED' || post.status === 'ARCHIVED') && !shownJob;
  const [chosenFileId, setChosenFileId] = useState<number | null>(null);

  const { view, selectedKey, isDirty, isSaving, actions } = editor;
  // 고치는 동안에도 원본의 강조가 사라지지 않게 저장된 내용으로 찾는다
  const selected = editor.tree.chunks.find(({ key }) => key === selectedKey);
  const [source] = selected?.sources ?? [];

  // 청크를 선택하면 그 청크의 원본 파일을 보인다. 그 뒤에 직접 고른 파일이 있으면 그것을 따른다
  const [followedKey, setFollowedKey] = useState(selectedKey);
  if (selectedKey !== followedKey) {
    setFollowedKey(selectedKey);
    if (source) {
      setChosenFileId(source.fileId);
    }
  }
  const file = files.find(({ id }) => id === chosenFileId) ?? files[0];
  const selection = selected && source && source.fileId === file?.id
    ? { key: selected.key, ...source, text: `${selected.title}\n${selected.content}` }
    : null;

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <header className="border-b bg-card px-6 py-3.5">
        <nav aria-label="현재 위치" className="text-xs text-muted-foreground">
          <Link href="/boards" className="hover:underline">문서 관리</Link>
          <span className="mx-1.5">›</span>
          <Link href={`/boards/${post.boardId}`} className="hover:underline">{boardName}</Link>
          <span className="mx-1.5">›</span>에디터 검수
        </nav>
        <div className="mt-1 flex items-center gap-2.5">
          <PostTitleView post={post} updatedAt={editor.tree.updatedAt} onRenamed={actions.applyRename} />
          <PostStatusTagView status={post.status} />
          <TagView tone="gray">총 {view.chunks.length}개 청크</TagView>
          <div className="ml-auto flex items-center gap-2">
            {isReadOnly && <PostCopyButtonView postId={post.id} title={post.title} />}
            <PostDeleteButtonView post={post} leaveToBoard />
          </div>
        </div>
      </header>
      <div className="grid min-h-0 flex-1 grid-cols-1 gap-4 p-4 lg:grid-cols-2 lg:grid-rows-[minmax(0,1fr)]">
        <section
          {...{ [EDIT_SCOPE]: PDF_SCOPE }}
          tabIndex={-1}
          aria-label="문서 원본 프리뷰"
          onBlur={(event) => leaveOnBlur(event, actions.leave)}
          className="flex min-h-[32rem] flex-col rounded-xl border bg-card outline-none lg:min-h-0"
        >
          <FileListView
            postId={post.id}
            files={files}
            parseJobs={parseJobs}
            isReadOnly={isReadOnly}
            selectedFileId={file?.id ?? null}
            onSelect={setChosenFileId}
          />
          {file
            ? <PdfViewer key={file.id} url={`/api/posts/${post.id}/files/${file.id}`} selection={selection} />
            : <p className="m-auto p-10 text-center text-sm text-muted-foreground">올린 파일이 없습니다.</p>}
        </section>
        <ChunkEditorView
          editor={editor}
          primaryAction={isReadOnly ? (
            <>
              {shownJob && (
                <IndexingJobStatusView
                  job={shownJob}
                  isInProgress={isIndexing(shownJob)}
                  isRetrying={indexing.isRetrying}
                  onRetry={indexing.onRetry}
                />
              )}
              {canPublish && <PublishButtonView postId={post.id} onStarted={indexing.onStarted} />}
            </>
          ) : (
            <ApproveButtonView
              postId={post.id}
              updatedAt={editor.tree.updatedAt}
              disabled={isDirty || isSaving || editor.hasConflict || parseJobs.isParsing}
              onConflict={actions.showConflict}
            />
          )}
        />
      </div>
    </div>
  );
}
