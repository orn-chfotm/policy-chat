import type { ReactNode } from 'react';

/** 목록 화면의 제목과 여백. */
export function PageFrameView({ title, description, children }: { title: ReactNode; description: string; children: ReactNode }) {
  return (
    <>
      <header className="border-b bg-card px-8 py-5">
        <h1 className="text-lg font-bold">{title}</h1>
        <p className="mt-1 text-sm text-muted-foreground">{description}</p>
      </header>
      <div className="w-full max-w-5xl space-y-5 p-8">{children}</div>
    </>
  );
}
