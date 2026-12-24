const formatter = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
});

/** 서버와 브라우저가 같은 글자를 그리도록 한국 시각으로 표시한다. */
export function formatDateTime(value: string) {
  const part = Object.fromEntries(formatter.formatToParts(new Date(value)).map(({ type, value: text }) => [type, text]));
  return `${part.year}-${part.month}-${part.day} ${part.hour}:${part.minute}`;
}
