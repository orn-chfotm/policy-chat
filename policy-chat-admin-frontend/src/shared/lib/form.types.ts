/** 입력창 이름별 오류 문구. 오류가 없는 필드는 넣지 않는다. */
export type FormErrors<T> = Partial<Record<keyof T, string>>;
