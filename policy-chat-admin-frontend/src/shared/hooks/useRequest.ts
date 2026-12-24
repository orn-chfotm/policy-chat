'use client';

import { useCallback, useRef, useState } from 'react';
import { handleRequestError } from '@/shared/api/handleRequestError';

/** 이벤트로 시작하는 요청을 실행한다. 요청 중의 연속 호출은 무시하고, 성공하면 true를 돌려준다. */
export function useRequest() {
  const running = useRef(false);
  const [isPending, setIsPending] = useState(false);

  const run = useCallback(
    async (task: () => Promise<void>, onError: (error: unknown) => void = handleRequestError) => {
      if (running.current) {
        return false;
      }
      running.current = true;
      setIsPending(true);
      try {
        await task();
        return true;
      } catch (error) {
        onError(error);
        return false;
      } finally {
        running.current = false;
        setIsPending(false);
      }
    },
    [],
  );

  return { run, isPending };
}
