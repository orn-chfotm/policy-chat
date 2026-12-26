/** 이 탭이 끝까지 확인해야 하는 색인 Job. 글마다 하나다. */
export interface WatchEntry {
  postId: number;
  jobId: number;
  boardName: string;
  title: string;
  /** false면 글 화면 갱신을 위해서만 확인하고 끝나도 알리지 않는다(다른 탭이 시작한 Job) */
  notify: boolean;
}

const STORAGE_KEY = 'policy-chat:indexing-watch';
const EMPTY: WatchEntry[] = [];
const listeners = new Set<() => void>();
let lastRaw: string | null = null;
let snapshot: WatchEntry[] = EMPTY;

function isEntry(value: unknown): value is WatchEntry {
  const entry = value as WatchEntry | null;
  return (
    typeof entry === 'object' && entry !== null
    && typeof entry.postId === 'number' && typeof entry.jobId === 'number'
    && typeof entry.boardName === 'string' && typeof entry.title === 'string'
    && typeof entry.notify === 'boolean'
  );
}

function readRaw(): string | null {
  try {
    return typeof sessionStorage === 'undefined' ? null : sessionStorage.getItem(STORAGE_KEY);
  } catch {
    return null;
  }
}

function parse(raw: string | null): WatchEntry[] {
  if (raw === null) {
    return EMPTY;
  }
  try {
    const value: unknown = JSON.parse(raw);
    return Array.isArray(value) ? value.filter(isEntry) : EMPTY;
  } catch {
    return EMPTY;
  }
}

/** 저장소의 값이 바뀐 때만 새 배열을 만든다. 같은 값이면 같은 참조를 돌려준다. */
function read(): WatchEntry[] {
  const raw = readRaw();
  if (raw !== lastRaw) {
    lastRaw = raw;
    snapshot = parse(raw);
  }
  return snapshot;
}

function write(entries: WatchEntry[]) {
  try {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(entries));
  } catch {
    // 저장하지 못해도 이 탭이 열려 있는 동안은 동작해야 하므로 무시한다
  }
  listeners.forEach((listener) => listener());
}

/** 감시 목록에 올린다. 같은 글의 항목은 새 값으로 바꾼다. */
export function registerWatch(entry: WatchEntry) {
  write([...read().filter(({ postId }) => postId !== entry.postId), entry]);
}

/** 글 화면이 열었을 때 이미 진행 중인 Job을 알림 없이 따라가도록 올린다. 이미 있으면 그대로 둔다. */
export function watchSilentlyIfAbsent(entry: Omit<WatchEntry, 'notify'>) {
  if (!read().some(({ postId }) => postId === entry.postId)) {
    registerWatch({ ...entry, notify: false });
  }
}

/**
 * 항목을 목록에서 빼고 돌려준다. 없으면 null이다.
 * 빼는 일과 알림 여부 결정이 한 번에 끝나므로 같은 Job을 두 번 알리지 않는다.
 */
export function takeWatch(postId: number): WatchEntry | null {
  const entries = read();
  const found = entries.find((entry) => entry.postId === postId) ?? null;
  if (found) {
    write(entries.filter((entry) => entry.postId !== postId));
  }
  return found;
}

export const watchStore = {
  subscribe(listener: () => void) {
    listeners.add(listener);
    return () => {
      listeners.delete(listener);
    };
  },
  get: read,
  getServer: () => EMPTY,
};
