package com.cheongyak.ai;

import java.util.List;

import jakarta.validation.constraints.NotNull;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;

import com.cheongyak.ai.EligibilityResult.Check;

// 자격 판정 API (WBS 5.22). 공고 분석 결과(JSON)와 사용자 정보를 받아 가능/불가/확인 필요 + 근거를 돌려준다.
// TODO(정민): 공고 번호만 받아 저장된 분석 결과(notice_analyses)를 읽도록 바꾼다 — AI 분석 API 가 dev 에 합쳐진 뒤
@RestController
@RequestMapping("/api/ai/eligibility")
public class EligibilityController {

	@PostMapping
	public Response judge(@RequestBody Request request) {
		EligibilityResult result = EligibilityJudge.judge(request.analysis(), request.profile());
		return new Response(result.verdict().name(), result.label(), result.checks());
	}

	public record Request(@NotNull JsonNode analysis, UserProfile profile) {
	}

	public record Response(String verdict, String label, List<Check> checks) {
	}

}
