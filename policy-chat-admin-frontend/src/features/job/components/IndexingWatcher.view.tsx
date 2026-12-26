'use client';

import { useIndexingWatcher } from '../hooks/useIndexingWatcher';

/** 발행·재시도로 시작한 색인 Job을 확인해 끝나면 알린다. 화면은 없고 레이아웃에 한 번만 둔다. */
export function IndexingWatcherView() {
  useIndexingWatcher();
  return null;
}
