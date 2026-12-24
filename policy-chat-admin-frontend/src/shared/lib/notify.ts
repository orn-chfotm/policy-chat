export interface Notice {
  id: number;
  message: string;
  kind: 'info' | 'error';
}

const DURATION_MS = 5000;
const EMPTY: Notice[] = [];
let notices: Notice[] = EMPTY;
let nextId = 1;
const listeners = new Set<() => void>();

function change(next: Notice[]) {
  notices = next;
  listeners.forEach((listener) => listener());
}

/** 화면 위쪽에 알림을 띄운다. 모든 알림은 이 함수를 거친다. */
export function notify(message: string, kind: Notice['kind'] = 'info') {
  const id = nextId++;
  change([...notices, { id, message, kind }]);
  setTimeout(() => dismissNotice(id), DURATION_MS);
}

export function dismissNotice(id: number) {
  change(notices.filter((notice) => notice.id !== id));
}

export const noticeStore = {
  subscribe(listener: () => void) {
    listeners.add(listener);
    return () => {
      listeners.delete(listener);
    };
  },
  get: () => notices,
  getServer: () => EMPTY,
};
