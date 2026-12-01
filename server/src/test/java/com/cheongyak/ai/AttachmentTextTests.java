package com.cheongyak.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;

import kr.dogfoot.hwplib.object.HWPFile;
import kr.dogfoot.hwplib.object.bodytext.paragraph.Paragraph;
import kr.dogfoot.hwplib.tool.blankfilemaker.BlankFileMaker;
import kr.dogfoot.hwplib.writer.HWPWriter;

// HWP·HWPX 본문 추출 (WBS 5.23). HWP 는 hwplib 로 빈 문서를 만들어 글을 넣고 다시 읽는다
class AttachmentTextTests {

	static byte[] hwp(String text) throws Exception {
		HWPFile file = BlankFileMaker.make();
		Paragraph p = file.getBodyText().getSectionList().get(0).getParagraph(0);
		p.getText().addString(text);
		p.getHeader().setCharacterCount(text.length() + 1);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		HWPWriter.toStream(file, out);
		return out.toByteArray();
	}

	static byte[] hwpx(String sectionXml) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(out)) {
			zip.putNextEntry(new ZipEntry("mimetype"));
			zip.write("application/hwp+zip".getBytes(StandardCharsets.UTF_8));
			zip.closeEntry();
			zip.putNextEntry(new ZipEntry("Contents/section0.xml"));
			zip.write(sectionXml.getBytes(StandardCharsets.UTF_8));
			zip.closeEntry();
		}
		return out.toByteArray();
	}

	@Test
	void detectsFileKinds() throws Exception {
		assertThat(AttachmentText.isPdf("%PDF-1.7".getBytes())).isTrue();
		byte[] h = hwp("공고");
		assertThat(AttachmentText.isHwp(h)).isTrue();
		assertThat(AttachmentText.isPdf(h)).isFalse();
		assertThat(AttachmentText.isHwpx(hwpx("<x/>"))).isTrue();
		assertThat(AttachmentText.isHwp("<html>".getBytes())).isFalse();
	}

	@Test
	void extractsTextFromHwp() throws Exception {
		String text = AttachmentText.toText(hwp("해링턴 플레이스 문래 입주자모집공고 당첨자 발표 2026-12-03"));
		assertThat(text).contains("해링턴 플레이스 문래").contains("당첨자 발표 2026-12-03");
	}

	@Test
	void extractsTextFromHwpxParagraphs() throws Exception {
		String xml = "<hs:sec><hp:p><hp:run><hp:t>모집공고 &amp; 일정</hp:t></hp:run></hp:p>"
				+ "<hp:p><hp:run><hp:t>청약통장 12개월 이상</hp:t></hp:run></hp:p></hs:sec>";
		String text = AttachmentText.toText(hwpx(xml));
		assertThat(text).isEqualTo("모집공고 & 일정\n청약통장 12개월 이상");
	}

	@Test
	void unsupportedOrEmptyFilesFail() throws Exception {
		assertThatThrownBy(() -> AttachmentText.toText("<html>로그인</html>".getBytes(StandardCharsets.UTF_8)))
				.isInstanceOf(IOException.class).hasMessageContaining("지원하지 않는");
		assertThatThrownBy(() -> AttachmentText.toText(hwpx("<hs:sec></hs:sec>")))
				.isInstanceOf(IOException.class).hasMessageContaining("글자를 찾지 못");
	}

}
