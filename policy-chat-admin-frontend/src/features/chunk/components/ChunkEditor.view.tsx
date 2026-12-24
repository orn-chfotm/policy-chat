'use client';

import {
  closestCenter, DndContext, type DragEndEvent, type DragMoveEvent, DragOverlay, KeyboardSensor, PointerSensor, useSensor, useSensors,
} from '@dnd-kit/core';
import { SortableContext, sortableKeyboardCoordinates, verticalListSortingStrategy } from '@dnd-kit/sortable';
import { List, ListCollapse, Plus, Save, Search } from 'lucide-react';
import { type ReactNode, useCallback, useMemo, useState } from 'react';
import { formatDateTime } from '@/shared/lib/formatDateTime';
import type { FormErrors } from '@/shared/lib/form.types';
import { Button } from '@/shared/ui/button';
import { ConfirmDialogView } from '@/shared/ui/ConfirmDialog.view';
import { Input } from '@/shared/ui/input';
import type { ChunkEditor } from '../hooks/useChunkEditor';
import { type DropPosition, getDepths, getDropPosition } from '../lib/chunkTree';
import type { ChunkValues } from '../types/chunk.types';
import { ChunkCardView, INDENT_PX, toChunkNumber } from './ChunkCard.view';

const NO_ERRORS: FormErrors<ChunkValues> = {};

interface Props {
  editor: ChunkEditor;
  /** 아래쪽 주 버튼 자리 */
  primaryAction: ReactNode;
}

/** 청크 카드 목록. 고치기, 끌어서 옮기기, 검색을 한다. */
export function ChunkEditorView({ editor, primaryAction }: Props) {
  const { view, tree, draft, errors, selectedKey, isDirty, isSaving, isReadOnly, isAsking, hasConflict, actions } = editor;
  const [query, setQuery] = useState('');
  const [isCompact, setIsCompact] = useState(false);
  const [openKey, setOpenKey] = useState<string | null>(null);
  const [drag, setDrag] = useState<{ key: string; position: DropPosition | null } | null>(null);
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 5 } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  );
  const onToggleDetail = useCallback((key: string) => setOpenKey((current) => (current === key ? null : key)), []);

  const depths = useMemo(() => getDepths(view.chunks), [view.chunks]);
  const needle = query.trim().toLowerCase();
  const items = view.chunks
    .map((chunk, index) => ({ chunk, number: index + 1 }))
    .filter(({ chunk }) => needle === '' || chunk.key === draft?.key || `${chunk.title}\n${chunk.content}`.toLowerCase().includes(needle));
  const keys = items.map(({ chunk }) => chunk.key);
  const dragged = drag && view.chunks.find(({ key }) => key === drag.key);

  const toPosition = ({ active, over, delta }: DragMoveEvent | DragEndEvent) =>
    over && getDropPosition(view.chunks, String(active.id), String(over.id), Math.round(delta.x / INDENT_PX));

  return (
    <section aria-label="청킹 에디터" className="flex min-h-0 flex-col rounded-xl border bg-card">
      <header className="border-b px-4 py-3">
        <h2 className="font-semibold">청킹 에디터 • 문단별 텍스트 편집</h2>
      </header>
      <div className="flex flex-wrap items-center gap-2 border-b px-4 py-2.5">
        <span className="rounded-md bg-secondary px-2.5 py-1 text-xs font-medium">전체 ({view.chunks.length})</span>
        <Button variant="ghost" size="sm" aria-pressed={isCompact} onClick={() => setIsCompact(!isCompact)}>
          {isCompact ? <List /> : <ListCollapse />}
          {isCompact ? '본문 보기' : '제목만 보기'}
        </Button>
        <label className="relative ml-auto">
          <Search className="absolute top-2 left-2.5 size-4 text-muted-foreground" />
          <Input value={query} onChange={(event) => setQuery(event.target.value)} aria-label="청크 내용 검색" placeholder="청크 내용 검색..." className="h-8 w-48 pl-8" />
        </label>
        {!isReadOnly && (
          <Button variant="outline" size="sm" disabled={isSaving} onClick={() => { setIsCompact(false); actions.add(); }}>
            <Plus />
            청크 추가
          </Button>
        )}
      </div>

      {hasConflict && (
        <div role="alert" className="flex items-center gap-3 border-b bg-[#fff4d6] px-4 py-2.5 text-sm text-[#7a5600]">
          <p className="flex-1">다른 곳에서 먼저 수정해 저장하거나 승인할 수 없습니다. 필요한 내용을 복사해 둔 뒤 최신 내용을 불러와 주세요. 불러오면 저장하지 않은 수정은 사라집니다.</p>
          <Button variant="outline" size="sm" onMouseDown={(event) => event.preventDefault()} onClick={actions.reload}>최신 내용 불러오기</Button>
        </div>
      )}

      <div className="min-h-0 flex-1 overflow-y-auto bg-muted p-4">
        {items.length === 0 && (
          <p className="py-16 text-center text-sm text-muted-foreground">
            {needle === '' ? '청크가 없습니다. PDF를 올리거나 청크를 직접 추가해주세요.' : '검색 결과가 없습니다.'}
          </p>
        )}
        <DndContext
          id="chunk-editor"
          sensors={sensors}
          collisionDetection={closestCenter}
          onDragStart={({ active }) => setDrag({ key: String(active.id), position: null })}
          onDragMove={(event) => setDrag({ key: String(event.active.id), position: toPosition(event) })}
          onDragEnd={(event) => {
            const position = toPosition(event);
            setDrag(null);
            if (position) {
              actions.move(String(event.active.id), position);
            }
          }}
          onDragCancel={() => setDrag(null)}
        >
          <SortableContext items={keys} strategy={verticalListSortingStrategy}>
            <ol className="space-y-3">
              {items.map(({ chunk, number }) => {
                const isDraft = chunk.key === draft?.key;
                return (
                  <ChunkCardView
                    key={chunk.key}
                    chunk={chunk}
                    number={number}
                    depth={drag?.key === chunk.key && drag.position ? drag.position.depth : depths.get(chunk.key) ?? 0}
                    isSelected={chunk.key === selectedKey}
                    isDirty={isDraft && isDirty}
                    isReadOnly={isReadOnly}
                    isSaving={isSaving}
                    isCompact={isCompact}
                    isDragDisabled={isReadOnly || isSaving || isDirty || needle !== ''}
                    errors={isDraft ? errors : NO_ERRORS}
                    tree={openKey === chunk.key ? view : null}
                    onToggleDetail={onToggleDetail}
                    actions={actions}
                  />
                );
              })}
            </ol>
          </SortableContext>
          <DragOverlay>
            {dragged && (
              <div className="rounded-lg border border-primary bg-card px-3 py-2 text-sm shadow-lg">
                <span className="font-medium">{dragged.title}</span>
                <span className="ml-2 text-xs text-muted-foreground">{toParentLabel(editor, drag.position)}</span>
              </div>
            )}
          </DragOverlay>
        </DndContext>
      </div>

      <footer className="flex items-center gap-3 border-t px-4 py-3">
        {!isReadOnly && (
          // 누르는 순간 카드에서 포커스가 나가면 저장할지 묻게 되므로 포커스를 옮기지 않는다
          <Button variant="outline" disabled={!isDirty || isSaving} onMouseDown={(event) => event.preventDefault()} onClick={() => void actions.save()}>
            <Save />
            저장
          </Button>
        )}
        <span className="text-xs text-muted-foreground">
          {isSaving ? '저장하는 중...' : `마지막 수정 ${formatDateTime(tree.updatedAt)}`}
          {isDirty && !isSaving && ' · 저장하지 않은 수정 있음'}
        </span>
        <div className="ml-auto">{primaryAction}</div>
      </footer>

      <ConfirmDialogView
        open={isAsking}
        title="수정한 내용을 저장할까요?"
        description="취소를 누르면 수정하기 전 내용으로 되돌립니다. Esc를 누르면 계속 수정합니다."
        confirmLabel="저장"
        isPending={isSaving}
        onConfirm={() => void actions.confirmLeave()}
        onCancel={actions.discard}
        onEscape={actions.resume}
        onRestoreFocus={actions.restoreFocus}
      />
    </section>
  );
}

function toParentLabel({ view }: ChunkEditor, position: DropPosition | null) {
  if (!position) {
    return '여기에는 놓을 수 없습니다';
  }
  const index = view.chunks.findIndex(({ key }) => key === position.parentKey);
  return index === -1 ? '최상위' : `${toChunkNumber(index + 1)} ${view.chunks[index]?.title}의 하위`;
}
