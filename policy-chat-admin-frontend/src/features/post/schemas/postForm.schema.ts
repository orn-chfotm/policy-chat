export const POST_TITLE_MAX = 200;
export const FILE_COUNT_MAX = 10;
export const FILE_SIZE_MAX = 20 * 1024 * 1024;

/** 게시글 제목의 오류 문구. 오류가 없으면 null이다. BE의 PostCreateRequest와 맞춘다. */
export function validatePostTitle(title: string): string | null {
  if (title.trim() === '') {
    return '제목을 입력해주세요.';
  }
  return title.trim().length > POST_TITLE_MAX ? `제목은 ${POST_TITLE_MAX}자까지 입력할 수 있습니다.` : null;
}

/** 올리기 전에 알 수 있는 파일 오류. 최종 검사는 BE가 한다. */
export function validateFiles(files: File[], existingCount: number): string | null {
  if (existingCount + files.length > FILE_COUNT_MAX) {
    return `파일은 게시글당 ${FILE_COUNT_MAX}개까지 올릴 수 있습니다.`;
  }
  const notPdf = files.find((file) => !file.name.toLowerCase().endsWith('.pdf'));
  if (notPdf) {
    return `PDF 파일만 올릴 수 있습니다: ${notPdf.name}`;
  }
  const tooLarge = files.find((file) => file.size > FILE_SIZE_MAX);
  return tooLarge ? `파일은 20MB까지 올릴 수 있습니다: ${tooLarge.name}` : null;
}
