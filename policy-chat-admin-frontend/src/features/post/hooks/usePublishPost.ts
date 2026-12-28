'use client';

import axios from 'axios';
import { useRef } from 'react';
import { handleRequestError } from '@/shared/api/handleRequestError';
import { useRequest } from '@/shared/hooks/useRequest';
import { publishPost } from '../api/post.api';

// randomUUID는 보안 컨텍스트(HTTPS, localhost)에만 있어 http://<서버 IP> 접속에서도 되는 getRandomValues를 쓴다
function createIdempotencyKey() {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('');
}

/** @param onStarted 발행 요청을 받아 만든 색인 Job을 넘긴다 */
export function usePublishPost<T>(postId: number, onStarted: (job: T) => void) {
  const { run, isPending } = useRequest();
  // 응답을 받지 못한 시도의 Idempotency-Key. 다시 보낼 때 같은 값을 써야 Job이 두 번 만들어지지 않는다
  const unansweredKey = useRef<string | null>(null);
  const onPublish = () =>
    run(
      async () => {
        unansweredKey.current ??= createIdempotencyKey();
        const job = await publishPost<T>(postId, unansweredKey.current);
        unansweredKey.current = null;
        onStarted(job);
      },
      (error) => {
        if (axios.isAxiosError(error) && error.response) {
          unansweredKey.current = null;
        }
        handleRequestError(error);
      },
    );
  return { onPublish, isPending };
}
