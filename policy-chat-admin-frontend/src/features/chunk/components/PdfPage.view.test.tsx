import { render, waitFor } from '@testing-library/react';
import type { PDFDocumentProxy } from 'pdfjs-dist';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { PdfPageView } from './PdfPage.view';

/** 글자 층에 올릴 조각. top은 jsdom에 없는 배치를 대신한다 */
const layer = vi.hoisted(() => ({ pieces: [] as { text: string; top: number }[] }));

vi.mock('pdfjs-dist', () => ({
  TextLayer: class {
    textDivs: HTMLElement[] = [];
    textContentItemsStr: string[] = [];
    private container: HTMLElement;
    constructor({ container }: { container: HTMLElement }) {
      this.container = container;
    }
    async render() {
      for (const { text, top } of layer.pieces) {
        const div = document.createElement('span');
        div.textContent = text;
        Object.defineProperty(div, 'offsetTop', { value: top });
        this.textDivs.push(div);
        this.textContentItemsStr.push(text);
        // pdfjs처럼 빈 조각은 화면에 붙이지 않는다
        if (text !== '') {
          this.container.append(div);
        }
      }
    }
    cancel() {}
  },
}));

const pdf = {
  getPage: async () => ({
    getViewport: () => ({ width: 600, height: 800 }),
    render: () => ({ promise: Promise.resolve(), cancel: () => {} }),
    streamTextContent: () => ({}),
  }),
} as unknown as PDFDocumentProxy;

/** 스크롤한 조각 */
let scrolled: Element[] = [];

beforeEach(() => {
  scrolled = [];
  HTMLElement.prototype.scrollIntoView = function scrollIntoView(this: HTMLElement) {
    scrolled.push(this);
  };
});

afterEach(() => {
  Reflect.deleteProperty(HTMLElement.prototype, 'scrollIntoView');
});

function renderPage(chunkText: string, query = '') {
  return render(<PdfPageView pdf={pdf} page={1} zoom={1} width={600} chunkText={chunkText} query={query} />);
}

const marked = (container: HTMLElement) => [...container.querySelectorAll('.chunk-mark')].map((div) => div.textContent);

const footerFirst = [
  { text: '가상 바닥글 안내', top: 760 },
  { text: '첫째 지어낸 문장', top: 100 },
  { text: '둘째 지어낸 문장', top: 130 },
];
const footerChunk = '첫째 지어낸 문장\n둘째 지어낸 문장\n가상 바닥글 안내';

it('0번 조각이 쪽 아래에 있어도 가장 위의 강조 조각으로 스크롤한다', async () => {
  layer.pieces = footerFirst;
  const { container } = renderPage(footerChunk);
  await waitFor(() => expect(scrolled).toHaveLength(1));
  expect(marked(container)).toHaveLength(3);
  expect(scrolled[0]?.textContent).toBe('첫째 지어낸 문장');
});

it('화면에 붙지 않은 빈 조각은 스크롤 대상으로 고르지 않는다', async () => {
  layer.pieces = [
    { text: '지어낸 앞부분', top: 200 },
    { text: '', top: 0 },
    { text: '지어낸 뒷부분', top: 230 },
  ];
  renderPage('지어낸 앞부분 지어낸 뒷부분');
  await waitFor(() => expect(scrolled).toHaveLength(1));
  expect(scrolled[0]?.textContent).toBe('지어낸 앞부분');
});

it('검색어가 있으면 첫 검색 조각으로 스크롤한다', async () => {
  layer.pieces = footerFirst;
  renderPage(footerChunk, '지어낸 문장');
  await waitFor(() => expect(scrolled).toHaveLength(1));
  expect(scrolled[0]?.textContent).toBe('첫째 지어낸 문장');
});

it('검색 조각은 위치가 아니라 번호가 가장 앞선 것으로 스크롤한다', async () => {
  layer.pieces = footerFirst;
  renderPage(footerChunk, '가상 바닥글');
  await waitFor(() => expect(scrolled).toHaveLength(1));
  expect(scrolled[0]?.textContent).toBe('가상 바닥글 안내');
});

it('강조가 없으면 스크롤하지 않는다', async () => {
  layer.pieces = footerFirst;
  const { container } = renderPage('쪽에 없는 엉뚱한 글');
  await waitFor(() => expect(container.querySelectorAll('.textLayer span')).toHaveLength(3));
  expect(marked(container)).toHaveLength(0);
  expect(scrolled).toHaveLength(0);
});
