// PDF.js가 실행 중에 내려받는 파일을 public에 복사한다. 외부 CDN을 쓰지 않는다
import { cpSync, rmSync } from 'node:fs';

const source = new URL('../node_modules/pdfjs-dist/', import.meta.url);
const target = new URL('../public/pdfjs/', import.meta.url);

rmSync(target, { recursive: true, force: true });
for (const name of ['cmaps', 'standard_fonts', 'wasm', 'iccs']) {
  cpSync(new URL(`${name}/`, source), new URL(`${name}/`, target), { recursive: true });
}
cpSync(new URL('build/pdf.worker.min.mjs', source), new URL('pdf.worker.min.mjs', target));
