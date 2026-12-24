'use client';

import { Plus } from 'lucide-react';
import { useId } from 'react';
import { useTextForm } from '@/shared/hooks/useTextForm';
import { Button } from './button';
import { Input } from './input';

interface Props {
  name: string;
  label: string;
  submitLabel: string;
  validate: (value: string) => string | null;
  onSubmit: (value: string) => Promise<void>;
}

/** 이름이나 제목 하나로 새 항목을 만드는 한 줄 폼. */
export function InlineCreateFormView({ name, label, submitLabel, validate, onSubmit }: Props) {
  const { value, setValue, error, isPending, onFormSubmit } = useTextForm({ name, validate, onSubmit });
  const errorId = useId();
  return (
    <form onSubmit={onFormSubmit} noValidate>
      <div className="flex gap-2">
        <Input
          name={name}
          value={value}
          onChange={(event) => setValue(event.target.value)}
          placeholder={label}
          aria-label={label}
          aria-invalid={error !== null}
          aria-describedby={error === null ? undefined : errorId}
          className="max-w-md bg-card"
        />
        <Button type="submit" disabled={isPending}>
          <Plus />
          {submitLabel}
        </Button>
      </div>
      {error !== null && <p id={errorId} className="mt-1.5 text-sm text-destructive">{error}</p>}
    </form>
  );
}
