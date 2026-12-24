export const BOARD_NAME_MAX = 100;

/** 게시판 이름의 오류 문구. 오류가 없으면 null이다. BE의 BoardCreateRequest와 맞춘다. */
export function validateBoardName(name: string): string | null {
  if (name.trim() === '') {
    return '게시판 이름을 입력해주세요.';
  }
  return name.trim().length > BOARD_NAME_MAX ? `게시판 이름은 ${BOARD_NAME_MAX}자까지 입력할 수 있습니다.` : null;
}
