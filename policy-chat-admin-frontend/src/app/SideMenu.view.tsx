'use client';

import { FileText, MessageSquareText, SquarePen } from 'lucide-react';
import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { cn } from '@/shared/lib/cn';

const MENUS = [
  { href: '/boards', label: '문서 관리', Icon: FileText, paths: ['/boards'] },
  { href: '/reviews', label: '에디터 검수', Icon: SquarePen, paths: ['/reviews', '/posts'] },
];

/** 왼쪽 메뉴. 동작하는 화면만 넣는다. */
export function SideMenuView() {
  const pathname = usePathname();
  return (
    <aside className="flex w-52 shrink-0 flex-col border-r bg-card">
      <div className="flex items-center gap-2.5 px-4 py-5">
        <span className="grid size-9 place-items-center rounded-lg bg-primary text-primary-foreground"><MessageSquareText className="size-5" /></span>
        <div>
          <p className="text-sm font-bold">Policy Chat Admin</p>
          <p className="text-xs text-muted-foreground">사내 규정 챗봇 관리</p>
        </div>
      </div>
      <nav aria-label="주 메뉴" className="space-y-1 p-2">
        {MENUS.map(({ href, label, Icon, paths }) => {
          const isCurrent = paths.some((path) => pathname.startsWith(path));
          return (
            <Link
              key={href}
              href={href}
              aria-current={isCurrent ? 'page' : undefined}
              className={cn(
                'flex items-center gap-2.5 rounded-md border-l-2 border-transparent px-3 py-2.5 text-sm text-muted-foreground hover:bg-secondary',
                isCurrent && 'border-primary bg-accent font-semibold text-accent-foreground',
              )}
            >
              <Icon className="size-4" />
              {label}
            </Link>
          );
        })}
      </nav>
    </aside>
  );
}
