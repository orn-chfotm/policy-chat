/** BE의 성공 응답. */
export interface SuccessResponse<T> {
  data: T;
}

/** BE의 실패 응답. 분기는 code로 한다. */
export interface FailResponse {
  code: string;
  message: string;
  details: { field: string; reason: string }[];
}
