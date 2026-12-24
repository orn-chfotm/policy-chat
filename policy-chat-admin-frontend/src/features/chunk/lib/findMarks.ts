/** 이보다 짧은 줄은 다른 곳의 같은 글자와 헷갈리기 쉬워 바로 이어질 때만 표시한다. */
const MIN_LINE_LENGTH = 4;

const normalize = (text: string) => text.normalize('NFKC').replace(/\s+/g, '').toLowerCase();

/** PDF 한 쪽의 글자 조각을 공백 없이 이어 붙인 글과, 각 조각이 끝나는 위치. */
function joinItems(items: string[]) {
  const ends: number[] = [];
  let text = '';
  for (const item of items) {
    text += normalize(item);
    ends.push(text.length);
  }
  return { text, ends };
}

function addItems(marks: Set<number>, ends: number[], start: number, end: number) {
  ends.forEach((itemEnd, index) => {
    const itemStart = ends[index - 1] ?? 0;
    if (itemStart < end && itemEnd > start) {
      marks.add(index);
    }
  });
}

/** 검색어가 걸친 글자 조각의 번호. 띄어쓰기와 대소문자는 무시한다. */
export function findQueryMarks(items: string[], query: string): Set<number> {
  const marks = new Set<number>();
  const target = normalize(query);
  if (target === '') {
    return marks;
  }
  const { text, ends } = joinItems(items);
  for (let at = text.indexOf(target); at !== -1; at = text.indexOf(target, at + target.length)) {
    addItems(marks, ends, at, at + target.length);
  }
  return marks;
}

/** 청크의 각 줄이 있는 글자 조각의 번호. 관리자가 고쳐 원본과 달라진 줄은 표시하지 않는다. */
export function findChunkMarks(items: string[], chunkText: string): Set<number> {
  const marks = new Set<number>();
  const { text, ends } = joinItems(items);
  let from = 0;
  for (const line of chunkText.split('\n').map(normalize).filter(Boolean)) {
    const at = line.length < MIN_LINE_LENGTH ? (text.startsWith(line, from) ? from : -1) : text.indexOf(line, from);
    if (at !== -1) {
      addItems(marks, ends, at, at + line.length);
      from = at + line.length;
    }
  }
  return marks;
}
