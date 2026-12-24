'use client';

import { getDocument, GlobalWorkerOptions, type PDFDocumentProxy } from 'pdfjs-dist';
import { useEffect, useState } from 'react';

// scripts/copy-pdf-assets.mjs가 복사해 둔 파일. 외부에서 받지 않는다
const ASSETS = '/pdfjs';
GlobalWorkerOptions.workerSrc = `${ASSETS}/pdf.worker.min.mjs`;

interface Loaded {
  url: string;
  pdf: PDFDocumentProxy | null;
}

/** PDF를 연다. 여는 중이면 undefined, 열지 못하면 null이다. */
export function usePdfDocument(url: string) {
  const [loaded, setLoaded] = useState<Loaded | null>(null);

  useEffect(() => {
    let isCancelled = false;
    const task = getDocument({
      url,
      cMapUrl: `${ASSETS}/cmaps/`,
      standardFontDataUrl: `${ASSETS}/standard_fonts/`,
      wasmUrl: `${ASSETS}/wasm/`,
      iccUrl: `${ASSETS}/iccs/`,
    });
    task.promise.then(
      (pdf) => !isCancelled && setLoaded({ url, pdf }),
      () => !isCancelled && setLoaded({ url, pdf: null }),
    );
    return () => {
      isCancelled = true;
      void task.destroy();
    };
  }, [url]);

  return loaded?.url === url ? loaded.pdf : undefined;
}
