import { type Notice, noticeStore } from './notify';

/** 테스트용. 알림은 5초 뒤 사라지므로, 띄운 적이 있는 알림을 따로 모아 둔다. */
export function recordNotices() {
  const seen = new Map<number, Notice>();
  const stop = noticeStore.subscribe(() => {
    noticeStore.get().forEach((notice) => seen.set(notice.id, notice));
  });
  return {
    all: () => [...seen.values()],
    messages: () => [...seen.values()].map(({ message }) => message),
    stop,
  };
}
