import 'server-only';
import { notFound } from 'next/navigation';
import type { ServerResult } from './server';

/** 상세 화면의 조회 결과를 꺼낸다. 대상이 없거나 주소가 잘못되면 not-found 화면을 보인다. */
export function unwrap<T>(result: ServerResult<T>): T {
  if (!result.ok) {
    notFound();
  }
  return result.data;
}
