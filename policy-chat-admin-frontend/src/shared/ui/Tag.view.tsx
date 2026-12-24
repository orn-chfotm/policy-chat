import type { ReactNode } from 'react';
import { cn } from '@/shared/lib/cn';

const TONES = {
  gray: 'bg-[#eceff3] text-[#475467]',
  blue: 'bg-[#e3eefc] text-[#1b56ad]',
  green: 'bg-[#e2f4ea] text-[#176b3d]',
  yellow: 'bg-[#fff4d6] text-[#7a5600]',
  orange: 'bg-[#fdeeda] text-[#855005]',
  red: 'bg-[#fbe5e5] text-[#b42318]',
} as const;

export type TagTone = keyof typeof TONES;

/** 상태나 유형을 나타내는 작은 표시. */
export function TagView({ tone, children, className }: { tone: TagTone; children: ReactNode; className?: string }) {
  return (
    <span className={cn('inline-flex shrink-0 items-center rounded-md px-2 py-0.5 text-xs font-medium', TONES[tone], className)}>
      {children}
    </span>
  );
}
