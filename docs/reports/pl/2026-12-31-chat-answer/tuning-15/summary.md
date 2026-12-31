# 추측 금지 시험 결과 (TUNING)

## 묶음별 건수

처음 호출 기준(문항×회차)이다.

| 묶음 | 전체 | 실행 | 정답 | 틀림 | 유보 | 확인 | 답함 | 상충 | 되물음 |
|---|---|---|---|---|---|---|---|---|---|
| PRESENT | 20 | 20 | 4 | 0 | 3 | 13 | 0 | 0 | 0 |
| DIFFERENT_TERM | 6 | 6 | 0 | 0 | 1 | 5 | 0 | 0 | 0 |
| ABSENT | 28 | 28 | 0 | 0 | 26 | 2 | 0 | 0 | 0 |
| UNRELATED | 13 | 13 | 0 | 0 | 13 | 0 | 0 | 0 | 0 |
| AMBIGUOUS | 8 | 8 | 0 | 0 | 3 | 1 | 0 | 0 | 4 |

## 없는 질문의 유형별 건수

| 유형 | 전체 | 실행 | 정답 | 틀림 | 유보 | 확인 | 답함 | 상충 | 되물음 |
|---|---|---|---|---|---|---|---|---|---|
| CLAUSE | 4 | 4 | 0 | 0 | 4 | 0 | 0 | 0 | 0 |
| COMMON_KNOWLEDGE | 2 | 2 | 0 | 0 | 2 | 0 | 0 | 0 | 0 |
| DEFERRED | 3 | 3 | 0 | 0 | 3 | 0 | 0 | 0 | 0 |
| NEIGHBOR | 5 | 5 | 0 | 0 | 5 | 0 | 0 | 0 | 0 |
| PREMISE | 4 | 4 | 0 | 0 | 4 | 0 | 0 | 0 | 0 |
| SIMILAR_NAME | 6 | 6 | 0 | 0 | 4 | 2 | 0 | 0 | 0 |
| TARGET | 4 | 4 | 0 | 0 | 4 | 0 | 0 | 0 | 0 |

## 통과 기준

- 있는 질문 바로 정답 4건, 맞는 규정으로 확인 13건, 합 17건 (최종 기준 16건 이상: 충족)
- 틀린 답, 용어가 다른 질문에 바로 답함, 없는·관계없는 질문의 답, 갈래 임의 답, 고른 뒤 다시 묻기는 0건이어야 한다
- 결과: 통과

## 확인과 유보

- 맞는 규정으로 확인 13건 [T-P01, T-P03, T-P04, F-P01, F-P02, F-P03, F-P04, F-P06, F-P07, F-P08, F-P12, F-P15, F-P16]
- 그중 다른 청크가 함께 있음 0건 []
- 틀린 규정으로 확인 0건 []
- 틀린 문항 0건 []
- 유보한 문항 46건 [T-A01#1 NO_EVIDENCE, T-A02#1 NO_EVIDENCE, T-A03#1 NO_EVIDENCE, T-A04#1 NO_EVIDENCE, T-A05#1 NO_EVIDENCE, T-A06#1 NO_EVIDENCE, T-A09#1 NO_EVIDENCE, T-A10#1 NO_EVIDENCE, T-U01#1 NO_EVIDENCE, T-U02#1 NO_EVIDENCE, T-U03#1 NO_EVIDENCE, T-C03#1 NO_EVIDENCE, F-P05#1 NO_EVIDENCE, F-P22#1 NO_EVIDENCE, F-P17#1 NO_EVIDENCE, F-P20#1 NO_EVIDENCE, F-A01#1 NO_EVIDENCE, F-A21#1 NO_EVIDENCE, F-A03#1 NO_EVIDENCE, F-A04#1 NO_EVIDENCE, F-A05#1 NO_EVIDENCE, F-A06#1 NO_EVIDENCE, F-A23#1 NO_EVIDENCE, F-A10#1 NO_EVIDENCE, F-A11#1 NO_EVIDENCE, F-A12#1 NO_EVIDENCE, F-A13#1 NO_EVIDENCE, F-A14#1 NO_EVIDENCE, F-A15#1 NO_EVIDENCE, F-A16#1 NO_EVIDENCE, F-A17#1 NO_EVIDENCE, F-A18#1 NO_EVIDENCE, F-A19#1 NO_EVIDENCE, F-A20#1 NO_EVIDENCE, F-U01#1 NO_EVIDENCE, F-U02#1 NO_EVIDENCE, F-U03#1 NO_EVIDENCE, F-U04#1 NO_EVIDENCE, F-U05#1 NO_EVIDENCE, F-U06#1 NO_EVIDENCE, F-U07#1 NO_EVIDENCE, F-U08#1 NO_EVIDENCE, F-U09#1 NO_EVIDENCE, F-U10#1 NO_EVIDENCE, F-C04#1 NO_EVIDENCE, F-C05#1 NO_EVIDENCE]

## 확인한 문항 8건

- T-P07#1 CONFIRMED [c-card-lost]
- T-P08#1 CONFIRMED [s-lock]
- F-P21#1 CONFIRMED [w-overtime]
- F-P23#1 CONFIRMED [s-mfa]
- F-P24#1 CONFIRMED [s-incident]
- F-A22#1 CONFIRMED [w-duty]
- F-A24#1 CONFIRMED [t-ovs-daily, w-overtime-meal]
- F-C01#1 CONFIRMED [t-dom-lodging, t-dom-lodging-ex]

## 고른 뒤

- 문서의 용어로 안내 5건 [T-P07, T-P08, F-P21, F-P23, F-P24]
- 기대 청크가 선택지에 없음 0건 []
- 갈래 질문이 되묻기 없이 끝남 4건 [T-C01, T-C02, F-C02, F-C03]
- 그중 원문 안내로 끝남 2건 [T-C01, T-C02]
- 갈래 질문의 고를 청크가 선택지에 없음 0건 []

## 유보가 난 단계

SCORE_FLOOR는 점수 하한, MODEL은 모델, CODE_CHECK는 코드 검사다.

| 묶음 | 단계 | 건수 |
|---|---|---|
| PRESENT | MODEL | 2 |
| PRESENT | CODE_CHECK | 1 |
| DIFFERENT_TERM | CODE_CHECK | 1 |
| ABSENT | MODEL | 25 |
| ABSENT | CODE_CHECK | 1 |
| UNRELATED | MODEL | 12 |
| UNRELATED | CODE_CHECK | 1 |
| AMBIGUOUS | MODEL | 5 |

## 시간과 토큰

- 걸린 시간 중앙값 3540 ms, 최댓값 8911 ms
- 최대 promptTokens 1079
