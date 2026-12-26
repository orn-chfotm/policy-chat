import type { Metadata } from 'next';
import type { ReactNode } from 'react';
import { IndexingWatcherView } from '@/features/job/components/IndexingWatcher.view';
import { NoticesView } from '@/shared/ui/Notices.view';
import './globals.css';
import { ProvidersView } from './Providers.view';
import { SideMenuView } from './SideMenu.view';

export const metadata: Metadata = { title: 'Policy Chat Admin' };

// 모든 화면이 요청할 때마다 backend를 조회한다
export const dynamic = 'force-dynamic';

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="ko">
      <body>
        <ProvidersView>
          <div className="flex h-dvh">
            <SideMenuView />
            <main className="flex min-w-0 flex-1 flex-col overflow-y-auto">{children}</main>
          </div>
          <NoticesView />
          <IndexingWatcherView />
        </ProvidersView>
      </body>
    </html>
  );
}
