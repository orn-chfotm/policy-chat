'use client';

import { X } from 'lucide-react';
import { useSyncExternalStore } from 'react';
import { cn } from '@/shared/lib/cn';
import { dismissNotice, noticeStore } from '@/shared/lib/notify';

/** {@link notify}로 띄운 알림. 레이아웃에 한 번만 둔다. */
export function NoticesView() {
  const notices = useSyncExternalStore(noticeStore.subscribe, noticeStore.get, noticeStore.getServer);
  return (
    <div aria-live="polite" className="pointer-events-none fixed top-4 left-1/2 z-[60] flex w-full max-w-md -translate-x-1/2 flex-col gap-2 px-4">
      {notices.map(({ id, message, kind }) => (
        <div
          key={id}
          role={kind === 'error' ? 'alert' : 'status'}
          className={cn(
            'pointer-events-auto flex items-start gap-3 rounded-lg border bg-card px-4 py-3 text-sm shadow-lg',
            kind === 'error' && 'border-destructive/40 text-destructive',
          )}
        >
          <span className="flex-1">{message}</span>
          <button type="button" aria-label="알림 닫기" onClick={() => dismissNotice(id)}>
            <X className="size-4" />
          </button>
        </div>
      ))}
    </div>
  );
}
