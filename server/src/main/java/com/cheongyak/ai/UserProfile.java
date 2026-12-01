package com.cheongyak.ai;

import java.math.BigDecimal;

// 자격 판정에 쓰는 사용자 정보. 모르는 값은 null 로 둔다 (그 항목은 "확인 필요" 가 된다)
public record UserProfile(
		String region,              // 현재 거주 지역 (예: "서울")
		Integer residenceMonths,    // 해당 지역 거주 개월 수
		Boolean homeless,           // 무주택 여부
		Boolean headOfHousehold,    // 세대주 여부
		Integer accountMonths,      // 청약통장 가입 개월 수
		Long accountDeposit,        // 청약통장 예치금 (원)
		Integer age,                // 만 나이
		BigDecimal incomePercent,   // 도시근로자 월평균소득 대비 % (예: 95)
		Long assetAmount,           // 자산 (원)
		Boolean reWinRestricted     // 재당첨 제한 해당 여부
) {
}
