package com.cheongyak.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import com.cheongyak.ai.EligibilityResult.Status;
import com.cheongyak.ai.EligibilityResult.Verdict;

@SpringBootTest
@AutoConfigureMockMvc
class EligibilityJudgeTests {

	private static final String ANALYSIS = """
			{
			  "eligibility": {
			    "residence": {"requiredRegion": "서울특별시", "minMonths": 24},
			    "homeless": {"required": true, "scope": "세대원 전원"},
			    "headOfHousehold": {"required": null},
			    "account": {"minMonths": 12, "minDepositByArea": null},
			    "age": {"min": 19},
			    "income": {"limitPercent": 120},
			    "asset": {"limitAmount": null},
			    "reWinRestriction": null
			  },
			  "evidence": [
			    {"field": "eligibility.residence.minMonths", "page": 3, "quote": "신청자는 해당 지역에 24개월 이상 거주"},
			    {"field": "eligibility.income.limitPercent", "page": 5, "quote": "월평균소득 120% 이하"}
			  ],
			  "unknowns": ["eligibility.asset.limitAmount"]
			}
			""";

	@Autowired
	MockMvc mockMvc;

	@Autowired
	ObjectMapper mapper;

	private JsonNode analysis() {
		return mapper.readTree(ANALYSIS);
	}

	private static UserProfile profile(String region, Integer residence, Boolean homeless, Integer account, Integer age, String income) {
		return new UserProfile(region, residence, homeless, null, account, null, age,
				income == null ? null : new BigDecimal(income), null, null);
	}

	@Test
	void allMetIsEligibleExceptUnknownsRemainNeedsCheck() {
		// 자산 기준은 공고문에서 못 찾았으므로(unknowns) 다른 건 다 맞아도 "확인 필요"
		EligibilityResult r = EligibilityJudge.judge(analysis(), profile("서울", 30, true, 20, 30, "100"));
		assertThat(r.verdict()).isEqualTo(Verdict.NEEDS_CHECK);
		assertThat(r.checks()).filteredOn(c -> c.status() == Status.FAIL).isEmpty();
		assertThat(r.checks()).anyMatch(c -> c.item().equals("자산") && c.status() == Status.UNKNOWN);
	}

	@Test
	void anyFailMakesIneligibleAndKeepsEvidence() {
		EligibilityResult r = EligibilityJudge.judge(analysis(), profile("서울", 10, true, 20, 30, "100"));
		assertThat(r.verdict()).isEqualTo(Verdict.INELIGIBLE);
		var residence = r.checks().stream().filter(c -> c.item().equals("거주 기간")).findFirst().orElseThrow();
		assertThat(residence.status()).isEqualTo(Status.FAIL);
		assertThat(residence.evidence().page()).isEqualTo(3);
		assertThat(residence.evidence().quote()).contains("24개월");
	}

	@Test
	void otherRegionFailsAndSkipsMonthsCheck() {
		EligibilityResult r = EligibilityJudge.judge(analysis(), profile("경기", 100, true, 20, 30, "100"));
		assertThat(r.verdict()).isEqualTo(Verdict.INELIGIBLE);
		assertThat(r.checks()).noneMatch(c -> c.item().equals("거주 기간"));
	}

	@Test
	void missingProfileValuesAreUnknownNotFail() {
		EligibilityResult r = EligibilityJudge.judge(analysis(), null);
		assertThat(r.verdict()).isEqualTo(Verdict.NEEDS_CHECK);
		assertThat(r.checks()).noneMatch(c -> c.status() == Status.FAIL);
	}

	@Test
	void incomeOverLimitFails() {
		EligibilityResult r = EligibilityJudge.judge(analysis(), profile("서울", 30, true, 20, 30, "130"));
		assertThat(r.verdict()).isEqualTo(Verdict.INELIGIBLE);
		assertThat(r.checks()).anyMatch(c -> c.item().equals("소득") && c.status() == Status.FAIL);
	}

	@Test
	void noConditionsAtAllNeedsCheck() {
		EligibilityResult r = EligibilityJudge.judge(mapper.readTree("{}"), profile("서울", 30, true, 20, 30, "100"));
		assertThat(r.verdict()).isEqualTo(Verdict.NEEDS_CHECK);
	}

	@Test
	void apiReturnsVerdictLabelAndChecks() throws Exception {
		String body = "{\"analysis\":" + ANALYSIS + ",\"profile\":{\"region\":\"서울\",\"residenceMonths\":10,\"homeless\":true,\"accountMonths\":20,\"age\":30,\"incomePercent\":100}}";
		mockMvc.perform(post("/api/ai/eligibility").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.verdict").value("INELIGIBLE"))
				.andExpect(jsonPath("$.label").value("불가"))
				.andExpect(jsonPath("$.checks[?(@.item=='거주 기간')].status").value("FAIL"));
	}

}
