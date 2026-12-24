'use client';

import { type FormEvent, useState } from 'react';
import { handleRequestError } from '@/shared/api/handleRequestError';
import { toFailResponse } from '@/shared/api/client';
import { useRequest } from './useRequest';

interface Options {
  /** BE 요청 필드 이름 */
  name: string;
  initial?: string;
  validate: (value: string) => string | null;
  onSubmit: (value: string) => Promise<void>;
}

/** 글자 입력창 하나짜리 폼. 검증 오류와 같은 필드의 BE 오류를 입력창 아래에 보인다. */
export function useTextForm({ name, initial = '', validate, onSubmit }: Options) {
  const [value, setValue] = useState(initial);
  const [error, setError] = useState<string | null>(null);
  const { run, isPending } = useRequest();

  const onFormSubmit = async (event: FormEvent) => {
    event.preventDefault();
    const invalid = validate(value);
    setError(invalid);
    if (invalid !== null) {
      return;
    }
    await run(
      async () => {
        await onSubmit(value.trim());
        setValue(initial);
      },
      (failure) => {
        const detail = toFailResponse(failure)?.details.find(({ field }) => field === name);
        if (detail) {
          setError(detail.reason);
        } else {
          handleRequestError(failure);
        }
      },
    );
  };

  return { value, setValue, error, isPending, onFormSubmit };
}
