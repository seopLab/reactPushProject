package com.cheongyak.ai;

import java.util.List;

// 자격 판정 결과: 전체 판정 + 항목별 근거
public record EligibilityResult(Verdict verdict, List<Check> checks) {

	public enum Verdict {
		ELIGIBLE("가능"), INELIGIBLE("불가"), NEEDS_CHECK("확인 필요");

		private final String label;

		Verdict(String label) {
			this.label = label;
		}

		public String label() {
			return label;
		}
	}

	public enum Status {
		PASS, FAIL, UNKNOWN
	}

	// item: 항목 이름, reason: 사용자에게 보여 줄 한 줄, evidence: 공고문 근거(없으면 null)
	public record Check(String item, Status status, String reason, Evidence evidence) {
	}

	public record Evidence(Integer page, String quote) {
	}

	public String label() {
		return verdict.label();
	}

}
