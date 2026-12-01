package com.cheongyak.ai;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import tools.jackson.databind.JsonNode;

import com.cheongyak.ai.EligibilityResult.Check;
import com.cheongyak.ai.EligibilityResult.Evidence;
import com.cheongyak.ai.EligibilityResult.Status;
import com.cheongyak.ai.EligibilityResult.Verdict;

// 자격 판정 (WBS 5.22). AI 는 공고문을 읽기만 하고, 가능/불가는 여기서 규칙 코드로 정한다 (AI 호출 0원).
// 규칙: 하나라도 못 맞추면 "불가" → 모르는 항목이 있으면 "확인 필요" → 전부 맞으면 "가능"
public final class EligibilityJudge {

	private static final String E = "eligibility.";

	private final JsonNode eligibility;
	private final JsonNode evidence;
	private final Set<String> unknowns = new HashSet<>();
	private final UserProfile profile;
	private final List<Check> checks = new ArrayList<>();

	private EligibilityJudge(JsonNode analysis, UserProfile profile) {
		this.eligibility = analysis.path("eligibility");
		this.evidence = analysis.path("evidence");
		analysis.path("unknowns").forEach(u -> unknowns.add(u.asString()));
		this.profile = profile == null ? new UserProfile(null, null, null, null, null, null, null, null, null, null) : profile;
	}

	public static EligibilityResult judge(JsonNode analysis, UserProfile profile) {
		EligibilityJudge judge = new EligibilityJudge(analysis, profile);
		judge.run();
		return judge.result();
	}

	private void run() {
		residence();
		flag("무주택", "homeless.required", profile.homeless(), "무주택자");
		flag("세대주", "headOfHousehold.required", profile.headOfHousehold(), "세대주");
		min("청약통장 가입 기간", "account.minMonths", profile.accountMonths(), "개월");
		deposit();
		min("나이", "age.min", profile.age(), "세");
		max("소득", "income.limitPercent", profile.incomePercent(), "% 이하");
		max("자산", "asset.limitAmount", profile.assetAmount() == null ? null : BigDecimal.valueOf(profile.assetAmount()), "원 이하");
		reWin();
		if (checks.isEmpty()) {
			checks.add(new Check("자격 조건", Status.UNKNOWN, "공고문에서 자격 조건을 찾지 못했어요. 공고문을 직접 확인해 주세요.", null));
		}
	}

	private EligibilityResult result() {
		boolean fail = checks.stream().anyMatch(c -> c.status() == Status.FAIL);
		boolean unknown = checks.stream().anyMatch(c -> c.status() == Status.UNKNOWN);
		Verdict verdict = fail ? Verdict.INELIGIBLE : unknown ? Verdict.NEEDS_CHECK : Verdict.ELIGIBLE;
		return new EligibilityResult(verdict, List.copyOf(checks));
	}

	// ---- 항목별 규칙 ----

	private void residence() {
		String region = text("residence.requiredRegion");
		Integer months = integer("residence.minMonths");
		if (region == null && months == null) {
			unknownIfNotFound("거주 요건", "residence.requiredRegion");
			return;
		}
		boolean regionOk = true;
		if (region != null) {
			String mine = profile.region();
			if (mine == null || mine.isBlank()) {
				add("거주 지역", Status.UNKNOWN, "거주 지역 정보가 없어요. (공고: " + region + " 거주자)", "residence.requiredRegion");
				regionOk = false;
			} else if (sameRegion(region, mine)) {
				add("거주 지역", Status.PASS, "공고 요건 " + region + " 거주 — 충족 (" + mine + ")", "residence.requiredRegion");
			} else {
				add("거주 지역", Status.FAIL, "공고 요건 " + region + " 거주자 — 내 지역은 " + mine + " (기타 지역 거주자는 순위가 밀릴 수 있어요)", "residence.requiredRegion");
				regionOk = false;
			}
		}
		if (months != null && regionOk) {
			compareMin("거주 기간", "residence.minMonths", months, profile.residenceMonths(), "개월");
		}
	}

	private void flag(String item, String path, Boolean have, String label) {
		JsonNode node = eligibility.path(path.replace(".required", "")).path("required");
		if (isEmpty(node)) {
			unknownIfNotFound(item, path);
			return;
		}
		if (!node.booleanValue()) {
			return; // 요건 아님
		}
		if (have == null) {
			add(item, Status.UNKNOWN, label + " 여부 정보가 없어요.", path);
		} else if (have) {
			add(item, Status.PASS, label + " 요건 — 충족", path);
		} else {
			add(item, Status.FAIL, label + "만 신청할 수 있어요 — 해당하지 않아요", path);
		}
	}

	private void min(String item, String path, Integer have, String unit) {
		Integer need = integer(path);
		if (need == null) {
			unknownIfNotFound(item, path);
			return;
		}
		compareMin(item, path, need, have, unit);
	}

	private void compareMin(String item, String path, int need, Integer have, String unit) {
		if (have == null) {
			add(item, Status.UNKNOWN, item + " 정보가 없어요. (공고: " + need + unit + " 이상)", path);
		} else if (have >= need) {
			add(item, Status.PASS, need + unit + " 이상 필요 — 내 " + have + unit + " 충족", path);
		} else {
			add(item, Status.FAIL, need + unit + " 이상 필요 — 내 " + have + unit + "으로 부족해요", path);
		}
	}

	private void max(String item, String path, BigDecimal have, String unit) {
		JsonNode node = node(path);
		if (isEmpty(node) || !node.isNumber()) {
			unknownIfNotFound(item, path);
			return;
		}
		BigDecimal limit = node.decimalValue();
		String shown = limit.stripTrailingZeros().toPlainString() + unit;
		if (have == null) {
			add(item, Status.UNKNOWN, item + " 정보가 없어요. (공고: " + shown + ")", path);
		} else if (have.compareTo(limit) <= 0) {
			add(item, Status.PASS, shown + " 기준 — 내 " + have.stripTrailingZeros().toPlainString() + " 충족", path);
		} else {
			add(item, Status.FAIL, shown + " 기준 — 내 " + have.stripTrailingZeros().toPlainString() + "으로 초과해요", path);
		}
	}

	// 예치금 기준은 신청 평형에 따라 달라서, 평형을 고르기 전에는 비교하지 않는다
	private void deposit() {
		JsonNode node = node("account.minDepositByArea");
		if (isEmpty(node) || !node.isObject() || node.isEmpty()) {
			unknownIfNotFound("청약통장 예치금", "account.minDepositByArea");
			return;
		}
		add("청약통장 예치금", Status.UNKNOWN, "예치금 기준은 신청 평형마다 달라요. 평형을 고른 뒤 확인해 주세요.", "account.minDepositByArea");
	}

	private void reWin() {
		String restriction = text("reWinRestriction");
		if (restriction == null) {
			unknownIfNotFound("재당첨 제한", "reWinRestriction");
			return;
		}
		Boolean restricted = profile.reWinRestricted();
		if (restricted == null) {
			add("재당첨 제한", Status.UNKNOWN, "재당첨 제한 해당 여부를 알 수 없어요. (" + restriction + ")", "reWinRestriction");
		} else if (restricted) {
			add("재당첨 제한", Status.FAIL, "재당첨 제한에 해당해요. (" + restriction + ")", "reWinRestriction");
		} else {
			add("재당첨 제한", Status.PASS, "재당첨 제한 해당 없음", "reWinRestriction");
		}
	}

	// ---- 도우미 ----

	private void unknownIfNotFound(String item, String path) {
		if (unknowns.contains(E + path) || unknowns.contains(E + path.substring(0, path.contains(".") ? path.indexOf('.') : path.length()))) {
			checks.add(new Check(item, Status.UNKNOWN, "공고문에서 " + item + " 기준을 찾지 못했어요. 공고문을 확인해 주세요.", null));
		}
	}

	private void add(String item, Status status, String reason, String path) {
		checks.add(new Check(item, status, reason, evidenceFor(E + path)));
	}

	private JsonNode node(String path) {
		JsonNode cur = eligibility;
		for (String part : path.split("\\.")) {
			cur = cur.path(part);
		}
		return cur;
	}

	private String text(String path) {
		JsonNode n = node(path);
		if (isEmpty(n)) {
			return null;
		}
		String s = n.asString().strip();
		return s.isEmpty() ? null : s;
	}

	private Integer integer(String path) {
		JsonNode n = node(path);
		return isEmpty(n) || !n.isNumber() ? null : n.intValue();
	}

	private static boolean isEmpty(JsonNode n) {
		return n == null || n.isNull() || n.isMissingNode();
	}

	// "서울특별시" 와 "서울" 처럼 한쪽이 다른 쪽을 포함하면 같은 지역으로 본다
	static boolean sameRegion(String a, String b) {
		String x = a.replaceAll("\\s+", "");
		String y = b.replaceAll("\\s+", "");
		return x.contains(y) || y.contains(x);
	}

	// 같은 항목에 대한 공고문 근거(쪽·원문)를 찾는다. 항목 경로가 겹치면 같은 근거로 본다
	private Evidence evidenceFor(String path) {
		for (JsonNode e : evidence) {
			String field = e.path("field").asString();
			if (!field.isEmpty() && (field.equals(path) || field.startsWith(path + ".") || path.startsWith(field + "."))) {
				JsonNode page = e.path("page");
				return new Evidence(page.isNumber() ? page.intValue() : null, e.path("quote").asString());
			}
		}
		return null;
	}

}
