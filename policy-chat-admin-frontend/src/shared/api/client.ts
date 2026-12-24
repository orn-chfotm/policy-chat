import axios from 'axios';
import type { FailResponse } from './response.types';

export const client = axios.create({ baseURL: '/api' });

/** BE가 보낸 실패 응답을 꺼낸다. 네트워크 오류이거나 BE 형식이 아니면 null이다. */
export function toFailResponse(error: unknown): FailResponse | null {
  const data: unknown = axios.isAxiosError(error) ? error.response?.data : null;
  return typeof data === 'object' && data !== null && 'code' in data && 'message' in data
    ? { details: [], ...data } as FailResponse
    : null;
}
