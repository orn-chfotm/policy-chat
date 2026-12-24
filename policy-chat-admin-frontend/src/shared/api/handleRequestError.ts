import { notify } from '@/shared/lib/notify';
import { toFailResponse } from './client';

/** 요청 실패를 알린다. 요청 본문에 규정 내용이 있을 수 있어 오류 객체를 로그에 남기지 않는다. */
export function handleRequestError(error: unknown) {
  const fail = toFailResponse(error);
  notify(fail?.details[0]?.reason ?? fail?.message ?? '서버에 연결하지 못했습니다. 잠시 후 다시 시도해주세요.', 'error');
}
