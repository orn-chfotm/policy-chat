'use client';

import { useSortable } from '@dnd-kit/sortable';
import { CSS } from '@dnd-kit/utilities';
import { GripVertical, Pencil, Trash2 } from 'lucide-react';
import { memo, useRef, useState } from 'react';
import type { FormErrors } from '@/shared/lib/form.types';
import { cn } from '@/shared/lib/cn';
import { Button } from '@/shared/ui/button';
import { ConfirmDialogView } from '@/shared/ui/ConfirmDialog.view';
import { TagView } from '@/shared/ui/Tag.view';
import { type ChunkEditorActions, EDIT_SCOPE, leaveOnBlur } from '../hooks/useChunkEditor';
import { CHUNK_TYPES, type ChunkNode, type ChunkTree, type ChunkValues } from '../types/chunk.types';
import { ChunkDetailView } from './ChunkDetail.view';

export const INDENT_PX = 22;

interface Props {
  chunk: ChunkNode;
  /** 목록에서의 번호. 1부터 */
  number: number;
  depth: number;
  isSelected: boolean;
  isDirty: boolean;
  isReadOnly: boolean;
  isSaving: boolean;
  isCompact: boolean;
  isDragDisabled: boolean;
  errors: FormErrors<ChunkValues>;
  /** 펼친 카드에만 넘긴다. 접힌 카드는 다른 청크가 바뀌어도 다시 그리지 않는다 */
  tree: ChunkTree | null;
  onToggleDetail: (key: string) => void;
  actions: ChunkEditorActions;
}

export const toChunkNumber = (number: number) => `CHUNK-${String(number).padStart(3, '0')}`;

function toSourceLabel({ sources }: ChunkNode) {
  const [first] = sources;
  if (!first) {
    return '직접 입력';
  }
  return first.pageStart === first.pageEnd ? `${first.pageStart}쪽` : `${first.pageStart}~${first.pageEnd}쪽`;
}

export const ChunkCardView = memo(function ChunkCardView({
  chunk, number, depth, isSelected, isDirty, isReadOnly, isSaving, isCompact, isDragDisabled, errors, tree, onToggleDetail, actions,
}: Props) {
  const { key, type, title, content, clauseNo } = chunk;
  const { attributes, listeners, setNodeRef, setActivatorNodeRef, transform, transition, isDragging } =
    useSortable({ id: key, disabled: isDragDisabled });
  const contentRef = useRef<HTMLTextAreaElement>(null);
  const [isRemoving, setIsRemoving] = useState(false);
  const label = toChunkNumber(number);
  const error = errors.title ?? errors.content;

  return (
    <li ref={setNodeRef} style={{ transform: CSS.Translate.toString(transform), transition, marginLeft: depth * INDENT_PX }}>
      <article
        {...{ [EDIT_SCOPE]: key }}
        tabIndex={-1}
        aria-label={`${label} ${title}`}
        onFocus={(event) => event.currentTarget.contains(event.target) && actions.activate(key)}
        onBlur={(event) => leaveOnBlur(event, actions.leave)}
        className={cn(
          'rounded-lg border bg-card p-3 outline-none',
          isSelected && 'border-primary bg-accent/60 ring-1 ring-primary',
          isDragging && 'opacity-40',
        )}
      >
        <header className="flex items-center gap-1.5">
          {!isReadOnly && (
            <button
              ref={setActivatorNodeRef}
              type="button"
              {...attributes}
              {...listeners}
              aria-label={`${label} 끌어서 옮기기`}
              className={cn('cursor-grab touch-none text-muted-foreground', isDragDisabled && 'opacity-30')}
            >
              <GripVertical className="size-4" />
            </button>
          )}
          <span className="rounded-md bg-secondary px-2 py-0.5 font-mono text-xs font-medium text-secondary-foreground">{label}</span>
          <TagView tone={CHUNK_TYPES[type].tone}>{CHUNK_TYPES[type].label}</TagView>
          {isDirty && <TagView tone="yellow">수정 중</TagView>}
          <Button variant="ghost" size="icon-xs" aria-label={`${label} 상세 ${tree ? '닫기' : '열기'}`} aria-expanded={tree !== null} onClick={() => onToggleDetail(key)}>
            <Pencil />
          </Button>
          {!isReadOnly && (
            <Button variant="ghost" size="icon-xs" aria-label={`${label} 삭제`} disabled={isSaving} onClick={() => setIsRemoving(true)}>
              <Trash2 />
            </Button>
          )}
          {isCompact && <span className="min-w-0 flex-1 truncate text-sm">{title}</span>}
          <span className="ml-auto max-w-[45%] shrink-0 truncate text-xs text-muted-foreground">
            {[clauseNo, toSourceLabel(chunk)].filter(Boolean).join(' · ')}
          </span>
        </header>

        {!isCompact && (
          <div className={cn('mt-2 rounded-md border bg-card px-3 py-2 focus-within:border-primary', error && 'border-destructive')}>
            <input
              name="title"
              aria-label={`${label} 제목`}
              aria-invalid={errors.title !== undefined}
              placeholder="청크 제목"
              value={title}
              readOnly={isReadOnly || isSaving}
              onChange={(event) => actions.change(key, { title: event.target.value })}
              className="w-full bg-transparent text-sm font-semibold outline-none"
            />
            {(type !== 'GROUP' || content !== '') && (
              <textarea
                ref={contentRef}
                name="content"
                aria-label={`${label} 본문`}
                aria-invalid={errors.content !== undefined}
                placeholder="본문"
                value={content}
                readOnly={isReadOnly || isSaving}
                onChange={(event) => actions.change(key, { content: event.target.value })}
                className="mt-1 block field-sizing-content max-h-96 min-h-12 w-full resize-none bg-transparent text-sm leading-relaxed outline-none"
              />
            )}
          </div>
        )}
        {error && <p className="mt-1.5 text-sm text-destructive">{error}</p>}

        {tree && (
          <ChunkDetailView
            chunk={chunk}
            tree={tree}
            errors={errors}
            isReadOnly={isReadOnly}
            isSaving={isSaving}
            onSplit={() => actions.split(key, contentRef.current?.selectionStart ?? 0)}
            actions={actions}
          />
        )}
      </article>
      <ConfirmDialogView
        open={isRemoving}
        title={`${label} 청크를 삭제할까요?`}
        description="바로 저장되며 되돌릴 수 없습니다. 하위 청크는 지우지 않고 한 단계 위로 올립니다."
        confirmLabel="삭제"
        isDestructive
        onConfirm={() => {
          setIsRemoving(false);
          actions.remove(key);
        }}
        onCancel={() => setIsRemoving(false)}
      />
    </li>
  );
});
