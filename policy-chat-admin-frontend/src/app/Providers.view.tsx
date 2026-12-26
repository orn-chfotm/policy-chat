'use client';

import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { type ReactNode, useState } from 'react';

/** Job 상태 폴링에 쓰는 TanStack Query를 제공한다. */
export function ProvidersView({ children }: { children: ReactNode }) {
  const [queryClient] = useState(() => new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } }));
  return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
}
