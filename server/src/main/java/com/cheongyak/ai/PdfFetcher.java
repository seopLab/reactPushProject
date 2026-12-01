package com.cheongyak.ai;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.springframework.stereotype.Component;

// 공고문 파일(PDF, 없으면 HWP·HWPX)을 주소에서 내려받는다. 이름은 PDF 가 먼저라 그대로 둔다
@Component
public class PdfFetcher {

	private final HttpClient http = HttpClient.newBuilder()
			.followRedirects(HttpClient.Redirect.NORMAL)
			.connectTimeout(Duration.ofSeconds(20))
			.build();

	public byte[] fetch(String url) throws IOException, InterruptedException {
		HttpRequest req = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(60))
				.header("User-Agent", "Mozilla/5.0")
				.build();
		HttpResponse<byte[]> res = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
		if (res.statusCode() != 200) {
			throw new IOException("PDF 다운로드 실패 " + res.statusCode());
		}
		byte[] body = res.body();
		// PDF·HWP·HWPX 만 받는다. 로그인 안내 같은 HTML 이 오면 여기서 실패시킨다
		if (!AttachmentText.isPdf(body) && !AttachmentText.isHwp(body) && !AttachmentText.isHwpx(body)) {
			throw new IOException("공고문 파일(PDF·HWP·HWPX)이 아닙니다.");
		}
		return body;
	}

}
