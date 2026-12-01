package com.cheongyak.ai;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import kr.dogfoot.hwplib.object.HWPFile;
import kr.dogfoot.hwplib.reader.HWPReader;
import kr.dogfoot.hwplib.tool.textextractor.TextExtractMethod;
import kr.dogfoot.hwplib.tool.textextractor.TextExtractor;

// 공고문 첨부 파일 종류 판별 + HWP·HWPX 본문 텍스트 추출 (WBS 5.23)
// PDF 는 Gemini 에 파일째 보내고, HWP·HWPX 는 여기서 글자만 뽑아 텍스트로 보낸다 (서버에 한글 프로그램 불필요)
final class AttachmentText {

	// HWPX 본문: <hp:t>글자</hp:t>, 문단 끝은 </hp:p>
	private static final Pattern TEXT_RUN = Pattern.compile("<hp:t(?:\\s[^>]*)?>(.*?)</hp:t>|</hp:p>", Pattern.DOTALL);
	private static final Pattern TAG = Pattern.compile("<[^>]+>");

	private AttachmentText() {
	}

	static boolean isPdf(byte[] d) {
		return d.length >= 5 && new String(d, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF");
	}

	// HWP 5.x 는 OLE(복합 문서) 파일이라 D0 CF 11 E0 로 시작한다
	static boolean isHwp(byte[] d) {
		return d.length >= 4 && (d[0] & 0xFF) == 0xD0 && (d[1] & 0xFF) == 0xCF && (d[2] & 0xFF) == 0x11 && (d[3] & 0xFF) == 0xE0;
	}

	// HWPX 는 zip 파일이라 PK 로 시작한다
	static boolean isHwpx(byte[] d) {
		return d.length >= 2 && d[0] == 'P' && d[1] == 'K';
	}

	/** HWP·HWPX 본문 글자를 뽑는다. 글자가 없거나(스캔본 등) 형식이 맞지 않으면 IOException */
	static String toText(byte[] data) throws IOException {
		String text;
		if (isHwp(data)) {
			text = hwp(data);
		} else if (isHwpx(data)) {
			text = hwpx(data);
		} else {
			throw new IOException("지원하지 않는 첨부 형식입니다. (PDF·HWP·HWPX 만 가능)");
		}
		text = text.replace("\r", "").replaceAll("[ \\t]+\n", "\n").replaceAll("\n{3,}", "\n\n").strip();
		if (text.isEmpty()) {
			throw new IOException("첨부 파일에서 글자를 찾지 못했습니다. (스캔 이미지일 수 있어요)");
		}
		return text;
	}

	private static String hwp(byte[] data) throws IOException {
		try {
			HWPFile file = HWPReader.fromInputStream(new ByteArrayInputStream(data));
			return TextExtractor.extract(file, TextExtractMethod.InsertControlTextBetweenParagraphText);
		} catch (Exception e) {
			throw new IOException("HWP 파일을 읽지 못했습니다: " + e.getMessage(), e);
		}
	}

	private static String hwpx(byte[] data) throws IOException {
		StringBuilder out = new StringBuilder();
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
			ZipEntry entry;
			boolean found = false;
			while ((entry = zip.getNextEntry()) != null) {
				String name = entry.getName();
				if (name.startsWith("Contents/section") && name.endsWith(".xml")) {
					found = true;
					appendSection(out, new String(zip.readAllBytes(), StandardCharsets.UTF_8));
				}
			}
			if (!found) {
				throw new IOException("HWPX 본문(Contents/section*.xml)을 찾지 못했습니다.");
			}
		}
		return out.toString();
	}

	private static void appendSection(StringBuilder out, String xml) {
		Matcher m = TEXT_RUN.matcher(xml);
		while (m.find()) {
			if (m.group(1) == null) {
				out.append('\n');   // 문단 끝
			} else {
				out.append(unescape(TAG.matcher(m.group(1)).replaceAll("")));
			}
		}
		out.append('\n');
	}

	private static String unescape(String s) {
		return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
	}

}
