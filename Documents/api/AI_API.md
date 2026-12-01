# AI API 명세 (ai 패키지)

> WBS 3.11 중 AI 부분. 오류는 모두 `{ "message": "사용자에게 보일 문구" }`.
> 브랜치가 `dev` 에 합쳐지기 전에는 해당 API 가 없다 (아래 "브랜치" 참고).

## 1. 공고 분석 실행 — `POST /api/ai/notices/{noticeId}/analysis`

공고문(PDF, 없으면 HWP·HWPX)을 읽어 분석하고 결과를 저장한다.
이미 분석한 공고는 AI 를 다시 부르지 않고 저장된 결과를 돌려준다 (공고당 AI 호출 1회).

- 브랜치: `feature/ai-notice-analyzer`(PDF), `feature/ai-hwp-text`(HWP·HWPX)
- 요청 본문 없음

응답 200
```json
{
  "noticeId": 12,
  "status": "DONE",
  "model": "gemini-2.5-flash",
  "analyzedAt": "2026-12-01T12:00:00",
  "result": { "meta": {}, "notice": {}, "schedule": {}, "supply": [], "eligibility": {}, "specialSupplies": [], "documents": [], "evidence": [], "unknowns": [] }
}
```

| 상태 | message |
|---|---|
| 404 | 공고 또는 모집공고문 PDF 를 찾을 수 없습니다. |
| 502 | 공고문 분석에 실패했습니다. (`status: FAILED` 로 기록, 다시 호출하면 재시도) |
| 503 | AI 분석 키(GEMINI_API_KEY)가 설정되지 않았습니다. |

## 2. 분석 결과 조회 — `GET /api/ai/notices/{noticeId}/analysis`

저장된 결과만 읽는다 (AI 호출 없음). 응답 형식은 1번과 같다. `FAILED` 면 `result` 가 없다.

| 상태 | message |
|---|---|
| 404 | 아직 분석되지 않은 공고입니다. |

## 3. 자격 판정 — `POST /api/ai/eligibility`

공고 분석 결과와 내 정보를 받아 가능 / 불가 / 확인 필요를 정한다. AI 호출 없음 (규칙 코드).

- 브랜치: `feature/ai-eligibility`
- 규칙: 못 맞추는 항목이 하나라도 있으면 `INELIGIBLE` → 모르는 항목이 있으면 `NEEDS_CHECK` → 전부 맞으면 `ELIGIBLE`
- 모르는 값(`null`)은 불가가 아니라 "확인 필요" 로 본다

요청
```json
{
  "analysis": { "eligibility": { "residence": { "requiredRegion": "서울특별시", "minMonths": 24 } }, "evidence": [], "unknowns": [] },
  "profile": {
    "region": "서울", "residenceMonths": 30, "homeless": true, "headOfHousehold": false,
    "accountMonths": 20, "accountDeposit": 3000000, "age": 30,
    "incomePercent": 100, "assetAmount": 200000000, "reWinRestricted": false
  }
}
```
`analysis` 는 1번 응답의 `result`. `profile` 의 값은 모두 선택(없으면 null).

응답 200
```json
{
  "verdict": "INELIGIBLE",
  "label": "불가",
  "checks": [
    {
      "item": "거주 기간", "status": "FAIL",
      "reason": "24개월 이상 필요 — 내 10개월으로 부족해요",
      "evidence": { "page": 3, "quote": "신청자는 해당 지역에 24개월 이상 거주" }
    }
  ]
}
```
- `verdict`: `ELIGIBLE` / `INELIGIBLE` / `NEEDS_CHECK`, `label` 은 화면에 그대로 쓸 한국어
- `checks[].status`: `PASS` / `FAIL` / `UNKNOWN`
- `evidence` 는 공고문 근거(쪽·원문). HWP 원본은 쪽을 알 수 없어 `page` 가 null
- 확인하는 항목: 거주 지역·기간, 무주택, 세대주, 청약통장 가입 기간·예치금, 나이, 소득, 자산, 재당첨 제한

## 알려진 한계

- 분석 API 는 지금 로그인 없이 열려 있다 (Gemini 비용). 로그인(5.2) 완료 후 막는다
- 자격 판정은 분석 결과를 직접 받는다. 공고 번호만 받는 형태는 분석 API 가 `dev` 에 합쳐진 뒤 바꾼다
