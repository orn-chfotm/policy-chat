'use client';

import { Button } from '@/shared/ui/button';

export default function ErrorPage({ reset }: { reset: () => void }) {
  return (
    <div className="m-auto space-y-4 p-8 text-center">
      <p className="font-medium">화면을 불러오지 못했습니다.</p>
      <p className="text-sm text-muted-foreground">잠시 후 다시 시도해주세요.</p>
      <Button onClick={reset}>다시 시도</Button>
    </div>
  );
}
