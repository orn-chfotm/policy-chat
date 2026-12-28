'use client';

import { ChevronLeft, ChevronRight, MoveHorizontal, Search } from 'lucide-react';
import { type FormEvent, useEffect, useRef, useState } from 'react';
import { notify } from '@/shared/lib/notify';
import { Button } from '@/shared/ui/button';
import { Input } from '@/shared/ui/input';
import { usePdfDocument } from '../hooks/usePdfDocument';
import { findQueryMarks } from '../lib/findMarks';
import type { ChunkSource } from '../types/chunk.types';
import { PdfPageView } from './PdfPage.view';

const ZOOMS = [0.5, 0.75, 1, 1.25, 1.5, 2];

export interface PdfSelection extends ChunkSource {
  key: string;
  text: string;
}

interface Props {
  url: string;
  /** 이 파일에서 만든, 지금 선택한 청크. 없으면 null */
  selection: PdfSelection | null;
}

/** 원본 PDF를 한 쪽씩 보인다. 청크를 선택하면 그 청크가 시작하는 쪽으로 간다. */
export default function PdfViewer({ url, selection }: Props) {
  const pdf = usePdfDocument(url);
  const [page, setPage] = useState(selection?.pageStart ?? 1);
  const [pageInput, setPageInput] = useState<string | null>(null);
  const [zoom, setZoom] = useState<number | null>(null);
  const [searchInput, setSearchInput] = useState('');
  const [query, setQuery] = useState('');
  const [width, setWidth] = useState(0);
  const areaRef = useRef<HTMLDivElement>(null);

  // 다른 청크를 선택했을 때만 옮긴다. 같은 청크를 고치는 동안에는 보던 쪽을 유지한다
  const [shownKey, setShownKey] = useState(selection?.key);
  if (selection && selection.key !== shownKey) {
    setShownKey(selection.key);
    setPage(selection.pageStart);
    setQuery('');
  }

  useEffect(() => {
    const area = areaRef.current;
    if (!area) {
      return;
    }
    const observer = new ResizeObserver(([entry]) => setWidth(Math.floor(entry?.contentRect.width ?? 0)));
    observer.observe(area);
    return () => observer.disconnect();
  }, []);

  const pageCount = pdf?.numPages ?? 0;
  const goTo = (next: number) => {
    setPageInput(null);
    if (next >= 1 && next <= pageCount) {
      setPage(next);
    }
  };

  const onSearch = async (event: FormEvent) => {
    event.preventDefault();
    const next = searchInput.trim();
    if (!pdf || next === '') {
      setQuery('');
      return;
    }
    // 같은 검색어를 다시 찾으면 다음 쪽부터, 새 검색어는 지금 쪽부터 찾는다
    const start = next === query ? page : page - 1;
    for (let offset = 0; offset < pageCount; offset++) {
      const candidate = ((start + offset) % pageCount) + 1;
      const { items } = await (await pdf.getPage(candidate)).getTextContent();
      if (findQueryMarks(items.map((item) => ('str' in item ? item.str : '')), next).size > 0) {
        setQuery(next);
        setPage(candidate);
        return;
      }
    }
    setQuery('');
    notify('원본에서 찾지 못했습니다.');
  };

  const chunkText = selection && page >= selection.pageStart && page <= selection.pageEnd ? selection.text : null;

  return (
    <>
      <div className="flex flex-wrap items-center gap-1.5 border-b px-4 py-2.5">
        <Button variant="ghost" size="icon-sm" aria-label="이전 쪽" disabled={page <= 1} onClick={() => goTo(page - 1)}><ChevronLeft /></Button>
        <form
          className="flex items-center gap-1.5 text-sm"
          onSubmit={(event) => {
            event.preventDefault();
            goTo(Number(pageInput));
          }}
        >
          <Input
            aria-label="쪽 번호"
            inputMode="numeric"
            value={pageInput ?? String(page)}
            onChange={(event) => setPageInput(event.target.value.replace(/\D/g, ''))}
            onBlur={() => setPageInput(null)}
            className="h-8 w-12 px-1 text-center"
          />
          <span className="text-muted-foreground">/ {pageCount || '-'}</span>
        </form>
        <Button variant="ghost" size="icon-sm" aria-label="다음 쪽" disabled={page >= pageCount} onClick={() => goTo(page + 1)}><ChevronRight /></Button>
        <select
          aria-label="확대"
          value={zoom ?? 'fit'}
          onChange={(event) => setZoom(event.target.value === 'fit' ? null : Number(event.target.value))}
          className="ml-2 h-8 rounded-md border border-input bg-card px-2 text-sm"
        >
          <option value="fit">폭 맞춤</option>
          {ZOOMS.map((value) => <option key={value} value={value}>{value * 100}%</option>)}
        </select>
        <Button variant="ghost" size="icon-sm" aria-label="폭에 맞추기" aria-pressed={zoom === null} onClick={() => setZoom(null)}><MoveHorizontal /></Button>
        <form onSubmit={(event) => void onSearch(event)} className="relative ml-auto">
          <Search className="absolute top-2 left-2.5 size-4 text-muted-foreground" />
          <Input value={searchInput} onChange={(event) => setSearchInput(event.target.value)} aria-label="원본 검색" placeholder="원본 검색 (Enter)" className="h-8 w-44 pl-8" />
        </form>
      </div>
      <div className="min-h-0 flex-1 overflow-auto bg-[#e9edf1] p-4 [scrollbar-gutter:stable]">
        <div ref={areaRef}>
          {pdf === undefined && <p className="py-16 text-center text-sm text-muted-foreground">원본을 여는 중...</p>}
          {pdf === null && <p className="py-16 text-center text-sm text-destructive">원본을 열지 못했습니다.</p>}
          {pdf && <PdfPageView pdf={pdf} page={page} zoom={zoom} width={width} chunkText={chunkText} pageStart={selection?.pageStart} query={query} />}
        </div>
      </div>
    </>
  );
}
