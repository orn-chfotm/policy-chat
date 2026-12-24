'use client';

import { type ReactNode, useRef } from 'react';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from './alert-dialog';

interface Props {
  open: boolean;
  title: string;
  description: ReactNode;
  confirmLabel: string;
  isDestructive?: boolean;
  isPending?: boolean;
  onConfirm: () => void;
  onCancel: () => void;
  /** Escape를 눌렀을 때. 없으면 취소와 같다 */
  onEscape?: () => void;
  /** 닫힌 뒤 포커스를 옮긴다. 없으면 열기 전의 자리로 돌아간다 */
  onRestoreFocus?: () => void;
}

/** 실행하기 전에 확인을 받는 대화상자. */
export function ConfirmDialogView({
  open, title, description, confirmLabel, isDestructive, isPending, onConfirm, onCancel, onEscape, onRestoreFocus,
}: Props) {
  const previous = useRef<Element | null>(null);
  return (
    <AlertDialog open={open}>
      <AlertDialogContent
        onOpenAutoFocus={() => {
          previous.current = document.activeElement;
        }}
        onEscapeKeyDown={() => {
          if (!isPending) {
            (onEscape ?? onCancel)();
          }
        }}
        onCloseAutoFocus={(event) => {
          event.preventDefault();
          if (onRestoreFocus) {
            onRestoreFocus();
          } else if (previous.current instanceof HTMLElement) {
            previous.current.focus();
          }
        }}
      >
        <AlertDialogHeader>
          <AlertDialogTitle>{title}</AlertDialogTitle>
          <AlertDialogDescription>{description}</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={isPending} onClick={onCancel}>취소</AlertDialogCancel>
          <AlertDialogAction disabled={isPending} variant={isDestructive ? 'destructive' : 'default'} onClick={onConfirm}>
            {confirmLabel}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
