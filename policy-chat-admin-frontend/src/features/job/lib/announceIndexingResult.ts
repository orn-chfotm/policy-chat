import { notify } from '@/shared/lib/notify';

/** 알림 문구에 쓰는 글 정보. 서버 값(제목)이 들어가므로 텍스트로만 렌더한다. */
export interface PostLabel {
  boardName: string;
  title: string;
}

/** 끝난 색인 Job을 알린다. 오류 원문은 넣지 않는다. 원인과 재시도는 글 화면에서 본다. */
export function announceIndexingResult({ boardName, title }: PostLabel, state: 'SUCCESS' | 'FAILED') {
  if (state === 'SUCCESS') {
    notify(`[${boardName}] '${title}' 글이 발행되었습니다.`);
  } else {
    notify(`[${boardName}] '${title}' 글을 발행하지 못했습니다.`, 'error');
  }
}
