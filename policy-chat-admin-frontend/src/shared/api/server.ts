import 'server-only';
import type { FailResponse, SuccessResponse } from './response.types';

export type ServerResult<T> =
  | { ok: true; data: T }
  | { ok: false; status: number; error: FailResponse };

/** Next.js 서버에서 backend를 조회한다. 4xx는 값으로 돌려주고 5xx는 던진다. */
export async function serverGet<T>(path: string): Promise<ServerResult<T>> {
  const response = await fetch(`${process.env.BE_INTERNAL_URL}${path}`, { cache: 'no-store' });
  if (response.ok) {
    return { ok: true, data: ((await response.json()) as SuccessResponse<T>).data };
  }
  if (response.status >= 500) {
    throw new Error(`backend ${response.status}: ${path}`);
  }
  return { ok: false, status: response.status, error: (await response.json()) as FailResponse };
}
