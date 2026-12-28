'use client';

import { type PDFDocumentProxy, TextLayer } from 'pdfjs-dist';
import { useEffect, useRef, useState } from 'react';
import { findChunkMarks, findChunkStart, findQueryMarks } from '../lib/findMarks';

interface Props {
  pdf: PDFDocumentProxy;
  page: number;
  /** 100%가 1이다. null이면 폭에 맞춘다 */
  zoom: number | null;
  width: number;
  /** 이 쪽에서 강조할 청크의 글. 없으면 null */
  chunkText: string | null;
  /** 선택한 청크가 시작하는 쪽 */
  pageStart?: number;
  query: string;
}

const CSS_UNITS = 96 / 72;

/** PDF 한 쪽을 그리고, 선택한 청크와 검색어의 위치를 글자 층에 표시한다. */
export function PdfPageView({ pdf, page, zoom, width, chunkText, pageStart, query }: Props) {
  const holderRef = useRef<HTMLDivElement>(null);
  const [layer, setLayer] = useState<{ page: number; divs: HTMLElement[]; items: string[] } | null>(null);
  const [hasFailed, setHasFailed] = useState(false);

  useEffect(() => {
    const holder = holderRef.current;
    if (!holder || width === 0) {
      return;
    }
    let cancel = () => {};
    let isCancelled = false;
    const draw = async () => {
      const pdfPage = await pdf.getPage(page);
      const scale = zoom === null ? width / pdfPage.getViewport({ scale: 1 }).width : zoom * CSS_UNITS;
      const viewport = pdfPage.getViewport({ scale });
      const canvas = document.createElement('canvas');
      const ratio = window.devicePixelRatio || 1;
      canvas.width = Math.floor(viewport.width * ratio);
      canvas.height = Math.floor(viewport.height * ratio);
      canvas.style.width = `${viewport.width}px`;
      canvas.style.height = `${viewport.height}px`;
      if (isCancelled) {
        return;
      }
      const rendering = pdfPage.render({ canvas, viewport, transform: ratio === 1 ? undefined : [ratio, 0, 0, ratio, 0, 0] });
      const container = document.createElement('div');
      container.className = 'textLayer';
      const textLayer = new TextLayer({ textContentSource: pdfPage.streamTextContent(), container, viewport });
      cancel = () => {
        rendering.cancel();
        textLayer.cancel();
      };
      await Promise.all([rendering.promise, textLayer.render()]);
      if (isCancelled) {
        return;
      }
      // 다 그린 뒤에 바꿔 끼워 쪽을 넘길 때 깜빡이지 않게 한다
      holder.style.width = `${viewport.width}px`;
      holder.style.height = `${viewport.height}px`;
      holder.style.setProperty('--total-scale-factor', String(scale));
      holder.replaceChildren(canvas, container);
      setHasFailed(false);
      setLayer({ page, divs: textLayer.textDivs, items: textLayer.textContentItemsStr });
    };
    draw().catch(() => {
      if (!isCancelled) {
        setHasFailed(true);
      }
    });
    return () => {
      isCancelled = true;
      cancel();
    };
  }, [pdf, page, zoom, width]);

  useEffect(() => {
    if (!layer) {
      return;
    }
    const chunkMarks = chunkText === null ? new Set<number>() : findChunkMarks(layer.items, chunkText);
    const queryMarks = findQueryMarks(layer.items, query);
    layer.divs.forEach((div, index) => {
      div.classList.toggle('chunk-mark', chunkMarks.has(index));
      div.classList.toggle('search-mark', queryMarks.has(index));
    });
    // 청크가 시작하는 쪽은 본문 순서로 처음 찾은 조각으로 간다. 쪽 위의 머리글이 뒤 쪽 본문과 맞기 때문이다.
    // 이어지는 쪽은 가장 위의 조각으로 간다. 조각 번호는 화면 위치 순서가 아닐 수 있고, 빈 조각의 div는 화면에 붙지 않아 뺀다
    const start = chunkText !== null && layer.page === pageStart ? findChunkStart(layer.items, chunkText) : undefined;
    const chunkTarget = start === undefined
      ? layer.divs
          .filter((div, index) => chunkMarks.has(index) && div.isConnected)
          .sort((a, b) => a.offsetTop - b.offsetTop)[0]
      : layer.divs[start];
    const target = queryMarks.size > 0 ? layer.divs[Math.min(...queryMarks)] : chunkTarget;
    target?.scrollIntoView({ block: 'center', behavior: 'smooth' });
  }, [layer, chunkText, pageStart, query]);

  return (
    <>
      {hasFailed && <p className="py-10 text-center text-sm text-destructive">이 쪽을 그리지 못했습니다.</p>}
      <div ref={holderRef} className="relative mx-auto bg-white shadow-sm" />
    </>
  );
}
