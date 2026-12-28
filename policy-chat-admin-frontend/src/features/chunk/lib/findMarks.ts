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

/**
 * 청크의 글을 줄과 표의 칸(`|`) 단위로 찾아 본문 순서대로 돌려준다.
 * 통째로 없으면(나란한 단, 고친 줄) 두 단어 이상 이어지는 묶음으로 나눠 찾고,
 * 찾은 글자가 절반 이하면 이 쪽에 없는 줄로 보고 버린다. 흔한 단어 하나는 아무 데서나 맞기 때문이다.
 */
function findRanges(items: string[], chunkText: string) {
  const { text, ends } = joinItems(items);
  const found: { start: number; end: number }[] = [];
  let from = 0;

  const isFree = (start: number, end: number) => found.every((used) => used.end <= start || used.start >= end);
  const search = (target: string, start: number) => {
    for (let at = text.indexOf(target, start); at !== -1; at = text.indexOf(target, at + 1)) {
      if (isFree(at, at + target.length)) {
        return at;
      }
    }
    return -1;
  };
  /** 앞서 찾은 곳 뒤에서, 없으면 쪽 처음부터 아직 쓰지 않은 곳. 짧은 글은 바로 이어지는 곳만 본다. */
  const locate = (target: string) => {
    if (target.length < MIN_LINE_LENGTH) {
      return text.startsWith(target, from) && isFree(from, from + target.length) ? from : -1;
    }
    const at = search(target, from);
    return at === -1 ? search(target, 0) : at;
  };
  const take = (target: string) => {
    const at = locate(target);
    if (at === -1) {
      return false;
    }
    from = at + target.length;
    found.push({ start: at, end: from });
    return true;
  };

  for (const part of chunkText.split(/[\n|]/)) {
    const whole = normalize(part);
    if (whole === '' || take(whole)) {
      continue;
    }
    const words = part.split(/\s+/).map(normalize).filter(Boolean);
    const before = { count: found.length, from };
    let length = 0;
    for (let start = 0; start < words.length;) {
      // 두 단어부터 늘린다. 앞부분이 없으면 더 긴 묶음도 없지만, 짧은 묶음은 이어지는 곳만 보므로 계속 늘린다
      let longest = start;
      for (let end = start + 2; end <= words.length; end += 1) {
        const target = words.slice(start, end).join('');
        if (locate(target) !== -1) {
          longest = end;
        } else if (target.length >= MIN_LINE_LENGTH) {
          break;
        }
      }
      if (longest === start) {
        start += 1;
      } else {
        const target = words.slice(start, longest).join('');
        take(target);
        length += target.length;
        start = longest;
      }
    }
    if (length * 2 <= whole.length) {
      found.length = before.count;
      from = before.from;
    }
  }

  return { ends, found };
}

/** 청크의 글이 있는 글자 조각의 번호. 번호 오름차순이다. */
export function findChunkMarks(items: string[], chunkText: string): Set<number> {
  const { ends, found } = findRanges(items, chunkText);
  const marks = new Set<number>();
  found.sort((a, b) => a.start - b.start).forEach(({ start, end }) => addItems(marks, ends, start, end));
  return marks;
}

/** 본문 순서로 처음 찾은 글이 시작하는 글자 조각의 번호. 없으면 undefined. */
export function findChunkStart(items: string[], chunkText: string): number | undefined {
  const { ends, found } = findRanges(items, chunkText);
  const first = found[0];
  return first && ends.findIndex((end) => end > first.start);
}
