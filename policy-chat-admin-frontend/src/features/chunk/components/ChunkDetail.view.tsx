'use client';

import { Combine, Link2, Scissors, X } from 'lucide-react';
import { type ComponentProps, type MouseEvent, type ReactNode, useState } from 'react';
import type { FormErrors } from '@/shared/lib/form.types';
import { Button } from '@/shared/ui/button';
import { ConfirmDialogView } from '@/shared/ui/ConfirmDialog.view';
import { Input } from '@/shared/ui/input';
import { TagView } from '@/shared/ui/Tag.view';
import { type ChunkEditorActions, keepFocusInCard } from '../hooks/useChunkEditor';
import { findMergeTarget, uniqueRelations } from '../lib/chunkTree';
import {
  CHUNK_TYPES, type ChunkNode, type ChunkTree, type ChunkType, type ChunkValues, RELATION_TYPES, type RelationType,
} from '../types/chunk.types';
import { toChunkNumber } from './ChunkCard.view';

interface Props {
  chunk: ChunkNode;
  tree: ChunkTree;
  errors: FormErrors<ChunkValues>;
  isReadOnly: boolean;
  isSaving: boolean;
  onSplit: () => void;
  actions: ChunkEditorActions;
}

/** 카드를 펼쳤을 때 보이는 유형, 조항 번호, 시행일, 연관 청크, 나누기와 합치기. */
export function ChunkDetailView({ chunk, tree, errors, isReadOnly, isSaving, onSplit, actions }: Props) {
  const { key, type } = chunk;
  const [isMerging, setIsMerging] = useState(false);
  const mergeTarget = findMergeTarget(tree.chunks, key);
  const isDisabled = isReadOnly || isSaving;
  const field = (name: 'clauseNo' | 'effectiveFrom' | 'effectiveTo') => ({
    name,
    value: chunk[name],
    disabled: isReadOnly,
    readOnly: isSaving,
    'aria-invalid': errors[name] !== undefined,
    onChange: (event: { target: { value: string } }) => actions.change(key, { [name]: event.target.value }),
    className: 'h-8 bg-card',
  });

  return (
    <div className="mt-3 space-y-3 border-t pt-3">
      <div className="grid grid-cols-2 gap-3 xl:grid-cols-4">
        <FieldView label="유형">
          <SelectView
            name="type"
            value={type}
            disabled={isDisabled}
            onChange={(event) => actions.change(key, { type: event.target.value as ChunkType })}
          >
            {Object.entries(CHUNK_TYPES).map(([value, { label }]) => <option key={value} value={value}>{label}</option>)}
          </SelectView>
        </FieldView>
        <FieldView label="조항 번호" error={errors.clauseNo}><Input {...field('clauseNo')} placeholder="제25조" /></FieldView>
        <FieldView label="시행 시작일"><Input {...field('effectiveFrom')} type="date" /></FieldView>
        <FieldView label="시행 종료일" error={errors.effectiveTo}><Input {...field('effectiveTo')} type="date" /></FieldView>
      </div>

      <ChunkRelationsView chunkKey={key} tree={tree} isDisabled={isDisabled} actions={actions} />

      {!isReadOnly && (
        <div className="flex gap-2">
          <Button variant="outline" size="sm" disabled={isSaving || type === 'GROUP'} onClick={onSplit} title="본문의 커서 위치에서 둘로 나눕니다">
            <Scissors />
            커서에서 나누기
          </Button>
          <Button variant="outline" size="sm" disabled={isSaving || mergeTarget === null} onClick={() => setIsMerging(true)}>
            <Combine />
            다음 청크와 합치기
          </Button>
        </div>
      )}
      <ConfirmDialogView
        open={isMerging}
        title="다음 청크와 합칠까요?"
        description={`"${mergeTarget?.title ?? ''}"의 본문을 이 청크 뒤에 붙이고 그 청크는 지웁니다. 바로 저장됩니다.`}
        confirmLabel="합치기"
        onConfirm={() => {
          setIsMerging(false);
          actions.merge(key);
        }}
        onCancel={() => setIsMerging(false)}
      />
    </div>
  );
}

function ChunkRelationsView({ chunkKey, tree, isDisabled, actions }: {
  chunkKey: string; tree: ChunkTree; isDisabled: boolean; actions: ChunkEditorActions;
}) {
  const [targetKey, setTargetKey] = useState('');
  const [relationType, setRelationType] = useState<RelationType>('COMMON');
  const relations = tree.relations.filter(({ sourceKey }) => sourceKey === chunkKey);
  const labels = new Map(tree.chunks.map(({ key, title }, index) => [key, `${toChunkNumber(index + 1)} ${title}`]));

  const onAdd = (event: MouseEvent<HTMLButtonElement>) => {
    keepFocusInCard(event.currentTarget);
    actions.changeRelations(chunkKey, uniqueRelations([...relations, { sourceKey: chunkKey, targetKey, relationType }]));
    setTargetKey('');
  };

  return (
    <section aria-label="연관 청크">
      <h3 className="mb-1.5 text-xs font-medium text-muted-foreground">연관 청크 {relations.length}개</h3>
      <ul className="space-y-1.5">
        {relations.map((relation) => (
          <li key={`${relation.targetKey}:${relation.relationType}`} className="flex items-center gap-2 rounded-md border bg-card px-2.5 py-1.5 text-sm">
            <TagView tone={RELATION_TYPES[relation.relationType].tone}>{RELATION_TYPES[relation.relationType].label}</TagView>
            <span className="min-w-0 flex-1 truncate">{labels.get(relation.targetKey)}</span>
            {!isDisabled && (
              <Button
                variant="ghost"
                size="icon-xs"
                aria-label={`${labels.get(relation.targetKey)} 연결 해제`}
                onClick={(event) => {
                  keepFocusInCard(event.currentTarget);
                  actions.changeRelations(chunkKey, relations.filter((candidate) => candidate !== relation));
                }}
              >
                <X />
              </Button>
            )}
          </li>
        ))}
      </ul>
      {!isDisabled && (
        <div className="mt-1.5 flex gap-2">
          <SelectView aria-label="함께 읽을 청크" value={targetKey} onChange={(event) => setTargetKey(event.target.value)} className="min-w-0 flex-1">
            <option value="">함께 읽을 청크 선택</option>
            {[...labels].filter(([key]) => key !== chunkKey).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
          </SelectView>
          <SelectView aria-label="연결 종류" value={relationType} onChange={(event) => setRelationType(event.target.value as RelationType)} className="w-20">
            {Object.entries(RELATION_TYPES).map(([value, { label }]) => <option key={value} value={value}>{label}</option>)}
          </SelectView>
          <Button variant="outline" size="sm" disabled={targetKey === ''} onClick={onAdd}>
            <Link2 />
            연관 청크 추가
          </Button>
        </div>
      )}
    </section>
  );
}

function FieldView({ label, error, children }: { label: string; error?: string; children: ReactNode }) {
  return (
    <label className="block text-xs font-medium text-muted-foreground">
      <span className="mb-1 block">{label}</span>
      {children}
      {error && <span className="mt-1 block text-destructive">{error}</span>}
    </label>
  );
}

function SelectView({ className = 'w-full', ...props }: ComponentProps<'select'>) {
  return <select {...props} className={`h-8 rounded-md border border-input bg-card px-2 text-sm font-normal text-foreground disabled:opacity-50 ${className}`} />;
}
