'use client';

import { useRouter } from 'next/navigation';
import { type FocusEvent, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { toFailResponse } from '@/shared/api/client';
import { handleRequestError } from '@/shared/api/handleRequestError';
import { useRequest } from '@/shared/hooks/useRequest';
import type { FormErrors } from '@/shared/lib/form.types';
import { notify } from '@/shared/lib/notify';
import { saveChunkTree } from '../api/chunk.api';
import { applyDraft, type ChunkDraft, isDirty, isDraftBaseSame, newDraft, openDraft } from '../lib/chunkDraft';
import { type DropPosition, mergeWithNext, moveChunk, removeChunk, splitChunk } from '../lib/chunkTree';
import { validateChunk } from '../schemas/chunkForm.schema';
import type { ChunkRelation, ChunkTree, ChunkValues } from '../types/chunk.types';

interface EditorState {
  /** 마지막으로 저장하거나 조회한 내용 */
  tree: ChunkTree;
  draft: ChunkDraft | null;
  errors: FormErrors<ChunkValues>;
  /** 원본에서 위치를 보여줄 청크 */
  selectedKey: string | null;
  /** 저장할지 묻는 중 */
  isAsking: boolean;
  hasConflict: boolean;
}

/** 포커스가 이 속성을 가진 영역 안에 있으면 편집을 끝낸 것으로 보지 않는다. 값은 청크의 key이거나 {@link PDF_SCOPE}다. */
export const EDIT_SCOPE = 'data-edit-scope';
export const PDF_SCOPE = 'pdf';

/**
 * {@link EDIT_SCOPE} 영역의 onBlur. 영역 안에서 포커스가 있던 버튼이 꺼진 것은 나간 것이 아니므로 영역에 포커스를 남긴다.
 * 영역에서 연 대화상자의 이벤트도 React 트리를 따라 올라오므로 영역 안의 것만 처리한다.
 */
export function leaveOnBlur(event: FocusEvent<HTMLElement>, leave: (nextFocus: EventTarget | null) => void) {
  const { currentTarget, target, relatedTarget } = event;
  if (!currentTarget.contains(target)) {
    return;
  }
  if (relatedTarget === null && target.matches(':disabled')) {
    currentTarget.focus();
    return;
  }
  leave(relatedTarget);
}

/** 누른 버튼이 사라지기 전에 포커스를 그 카드로 옮긴다. */
export const keepFocusInCard = (button: HTMLElement) => button.closest<HTMLElement>(`[${EDIT_SCOPE}]`)?.focus();

/** 화면에서 청크 카드를 찾아 고칠 입력창으로 포커스를 옮긴다. */
function focusCard(key: string | null) {
  const card = [...document.querySelectorAll<HTMLElement>(`[${EDIT_SCOPE}]`)]
    .find((element) => element.getAttribute(EDIT_SCOPE) === key);
  const field = card?.querySelector<HTMLElement>('[aria-invalid="true"]') ?? card?.querySelector<HTMLElement>('textarea, input');
  field?.focus();
}

/**
 * 청크 편집기의 상태. 한 번에 청크 하나만 고친다.
 * 고친 채 다른 곳으로 포커스를 옮기면 저장할지 묻고, 취소하면 고치기 전으로 되돌린다.
 * 옮기기·나누기·합치기·삭제는 바로 저장한다.
 */
export function useChunkEditor(postId: number, serverTree: ChunkTree, isReadOnly: boolean) {
  const router = useRouter();
  const { run, isPending: isSaving } = useRequest();
  const [state, setState] = useState<EditorState>({
    tree: serverTree, draft: null, errors: {}, selectedKey: null, isAsking: false, hasConflict: false,
  });
  // blur와 focus가 다시 그리기 전에 이어서 오므로 최신 값을 따로 들고 있는다
  const latest = useRef(state);
  const update = useCallback((patch: Partial<EditorState>) => {
    latest.current = { ...latest.current, ...patch };
    setState(latest.current);
  }, []);
  const isCommitting = useRef(false);
  const newKeyCount = useRef(0);
  /** 묻는 창이 닫힌 뒤 포커스를 둘 곳 */
  const restoreFocus = useRef<() => void>(() => {});

  // 추출이 끝나거나 새로고침해 서버의 내용이 새로 오면 이어받는다
  useEffect(() => {
    const { tree, draft } = latest.current;
    if (Date.parse(serverTree.updatedAt) <= Date.parse(tree.updatedAt)) {
      return;
    }
    if (draft !== null && isDirty(tree, draft) && !isDraftBaseSame(draft, tree, serverTree)) {
      update({ hasConflict: true });
      return;
    }
    const reopened = draft?.base ? openDraft(serverTree, draft.key) : draft;
    const isEditing = isDirty(tree, draft);
    update({ tree: serverTree, draft: isEditing && draft && reopened ? { ...draft, base: reopened.base } : reopened });
  }, [serverTree, update]);

  const dirty = isDirty(state.tree, state.draft);
  useEffect(() => {
    if (!dirty) {
      return;
    }
    const warn = (event: BeforeUnloadEvent) => event.preventDefault();
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dirty]);

  const actions = useMemo(() => {
    const nextKey = () => `new-${++newKeyCount.current}`;

    /** 고치던 청크로 포커스를 돌린다. 포커스가 없으면 나갈 때 저장할지 물을 수 없다. */
    const returnToDraft = () => {
      const { draft, isAsking } = latest.current;
      if (draft !== null && !isAsking) {
        setTimeout(() => focusCard(draft.key));
      }
    };

    /** 트리를 저장하고 서버가 돌려준 내용으로 바꾼다. 실패하면 고치던 내용을 그대로 둔다. */
    const commit = (next: ChunkTree, clearsDraft: boolean, onFail?: () => void) =>
      run(
        async () => {
          isCommitting.current = true;
          const saved = await saveChunkTree(postId, next).finally(() => {
            isCommitting.current = false;
          });
          const selectedIndex = next.chunks.findIndex(({ key }) => key === latest.current.selectedKey);
          update({
            tree: saved,
            hasConflict: false,
            selectedKey: saved.chunks[selectedIndex]?.key ?? null,
            ...(clearsDraft && { draft: null, errors: {} }),
          });
        },
        (error) => {
          onFail?.();
          if (toFailResponse(error)?.code === 'POST_EDIT_CONFLICT') {
            update({ hasConflict: true });
          } else {
            handleRequestError(error);
          }
          returnToDraft();
        },
      );

    /** 고치던 청크를 검사한다. 오류가 있으면 입력창 아래에 보인다. */
    const isDraftValid = () => {
      const { draft } = latest.current;
      const errors = draft === null ? {} : validateChunk(draft.values);
      update({ errors });
      const isValid = Object.keys(errors).length === 0;
      if (!isValid) {
        returnToDraft();
      }
      return isValid;
    };

    const current = () => applyDraft(latest.current.tree, latest.current.draft);

    const activate = (key: string) => {
      const { tree, draft, isAsking } = latest.current;
      if (isAsking || draft?.key === key || isDirty(tree, draft)) {
        return;
      }
      update({ selectedKey: key, errors: {}, draft: isReadOnly ? null : openDraft(tree, key) });
    };

    const save = async () => {
      const { tree, draft } = latest.current;
      if (!isDirty(tree, draft)) {
        return true;
      }
      return isDraftValid() && commit(current(), true);
    };

    return {
      activate,
      save,

      change: (key: string, values: Partial<ChunkValues>) => {
        activate(key);
        const { draft } = latest.current;
        if (draft?.key === key) {
          update({ draft: { ...draft, values: { ...draft.values, ...values } } });
        }
      },

      changeRelations: (key: string, relations: ChunkRelation[]) => {
        const { draft } = latest.current;
        if (draft?.key === key) {
          update({ draft: { ...draft, relations } });
        }
      },

      /** 포커스가 나갈 때 부른다. 고친 내용이 있으면 저장할지 묻는다. */
      leave: (nextFocus: EventTarget | null) => {
        const { tree, draft, isAsking } = latest.current;
        const next = nextFocus instanceof HTMLElement ? nextFocus : null;
        const scope = next?.closest(`[${EDIT_SCOPE}]`)?.getAttribute(EDIT_SCOPE);
        const isStaying = scope === draft?.key || scope === PDF_SCOPE || next?.closest('[role="alertdialog"]');
        // 저장하는 동안 버튼이 꺼지거나 다른 창으로 옮긴 것은 나간 것이 아니다
        if (draft === null || isAsking || isStaying || isCommitting.current || !document.hasFocus()) {
          return;
        }
        if (isDirty(tree, draft)) {
          restoreFocus.current = () => next?.focus();
          update({ isAsking: true });
        } else {
          update({ draft: null, errors: {} });
        }
      },

      /** 묻는 창에서 저장을 골랐다. 저장하지 못하면 고치던 청크로 돌아간다. */
      confirmLeave: async () => {
        const { draft } = latest.current;
        if (!(await save())) {
          restoreFocus.current = () => focusCard(draft?.key ?? null);
        }
        update({ isAsking: false });
      },

      /** 묻는 창에서 취소를 골랐다. 고치기 전으로 되돌린다. */
      discard: () => update({ draft: null, errors: {}, isAsking: false }),

      /** 묻는 창을 Escape로 닫았다. 계속 고친다. */
      resume: () => {
        const key = latest.current.draft?.key ?? null;
        restoreFocus.current = () => focusCard(key);
        update({ isAsking: false });
      },

      restoreFocus: () => restoreFocus.current(),

      add: () => {
        if (isDirty(latest.current.tree, latest.current.draft)) {
          return;
        }
        const key = nextKey();
        update({ draft: newDraft(key), errors: {}, selectedKey: key });
        setTimeout(() => focusCard(key));
      },

      split: (key: string, position: number) => {
        if (!isDraftValid()) {
          return;
        }
        const tree = current();
        const chunks = splitChunk(tree.chunks, key, position, nextKey());
        if (chunks === null) {
          notify('본문에서 나눌 위치에 커서를 둔 뒤 다시 눌러주세요.', 'error');
          return;
        }
        void commit({ ...tree, chunks }, true);
      },

      merge: (key: string) => {
        if (isDraftValid()) {
          void commit(mergeWithNext(current(), key), true);
        }
      },

      remove: (key: string) => {
        const { tree, draft } = latest.current;
        if (draft?.key === key && draft.base === null) {
          update({ draft: null, errors: {}, selectedKey: null });
          return;
        }
        void commit(removeChunk(tree, key), true);
      },

      move: (key: string, position: DropPosition) => {
        const { tree, draft } = latest.current;
        const chunks = moveChunk(tree.chunks, key, position);
        const isSame = chunks.every((chunk, index) =>
          chunk.key === tree.chunks[index]?.key && chunk.parentKey === tree.chunks[index].parentKey);
        if (isSame || isDirty(tree, draft)) {
          return;
        }
        update({ tree: { ...tree, chunks }, draft: null });
        void commit({ ...tree, chunks }, true, () => update({ tree }));
      },

      /** 제목을 저장한 뒤 부른다. 다음 저장에 쓸 시각을 바꾸고 화면을 새로 그린다. 고치던 내용은 그대로 둔다. */
      applyRename: (updatedAt: string) => {
        update({ tree: { ...latest.current.tree, updatedAt } });
        router.refresh();
      },

      /** 저장이 아닌 요청이 동시 편집으로 거절되면 부른다. 충돌 안내만 켜고 고치던 내용은 그대로 둔다. */
      showConflict: () => update({ hasConflict: true }),

      /** 고치던 내용을 버리고 서버의 내용을 다시 받는다. */
      reload: () => {
        update({ draft: null, errors: {}, hasConflict: false });
        router.refresh();
      },
    };
  }, [isReadOnly, postId, router, run, update]);

  return { ...state, view: applyDraft(state.tree, state.draft), isDirty: dirty, isSaving, isReadOnly, actions };
}

export type ChunkEditor = ReturnType<typeof useChunkEditor>;
export type ChunkEditorActions = ChunkEditor['actions'];
