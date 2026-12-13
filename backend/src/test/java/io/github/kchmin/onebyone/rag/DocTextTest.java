package io.github.kchmin.onebyone.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.github.kchmin.onebyone.rag.DocText.Part;

class DocTextTest {

	/** 이름 → 내용으로 압축 파일을 만든다. (Word, Excel 등의 파일은 XML을 압축한 것이다) */
	static byte[] zip(Map<String, String> files) throws Exception {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
			for (Map.Entry<String, String> file : files.entrySet()) {
				zip.putNextEntry(new ZipEntry(file.getKey()));
				zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
				zip.closeEntry();
			}
		}
		return bytes.toByteArray();
	}

	static byte[] pdf(String... pages) throws Exception {
		try (PDDocument document = new PDDocument(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
			for (String text : pages) {
				PDPage page = new PDPage();
				document.addPage(page);
				try (PDPageContentStream content = new PDPageContentStream(document, page)) {
					content.beginText();
					content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
					content.newLineAtOffset(72, 700);
					content.showText(text);
					content.endText();
				}
			}
			document.save(bytes);
			return bytes.toByteArray();
		}
	}

	@Test
	@DisplayName("확장자는 마지막 점부터이고 소문자로 본다")
	void extension() {
		assertThat(DocText.extension("규정.v2.PDF")).isEqualTo(".pdf");
		assertThat(DocText.extension("README")).isEmpty();
		assertThat(DocText.extension(".gitignore")).isEmpty();
	}

	@Test
	@DisplayName("글 파일: UTF-8, UTF-16, 예전 한글 Windows 인코딩을 읽는다")
	void 글_파일() {
		String text = "환불 규정\n7일 이내";
		byte[] withBom = ("\uFEFF" + text).getBytes(StandardCharsets.UTF_8);
		byte[] utf16 = ("\uFEFF" + text).getBytes(StandardCharsets.UTF_16LE);
		byte[] utf16be = ("\uFEFF" + text).getBytes(StandardCharsets.UTF_16BE);

		assertThat(DocText.extract("a.txt", text.getBytes(StandardCharsets.UTF_8))).containsExactly(new Part("", text));
		assertThat(DocText.extract("a.md", withBom)).containsExactly(new Part("", text));
		assertThat(DocText.extract("a.csv", utf16)).containsExactly(new Part("", text));
		assertThat(DocText.extract("a.log", utf16be)).containsExactly(new Part("", text));
		assertThat(DocText.extract("메모", text.getBytes(Charset.forName("EUC-KR")))).containsExactly(new Part("", text));
		// 완성형에 없는 글자(똠)도 읽는다.
		assertThat(DocText.extract("a.txt", "똠방각하".getBytes(Charset.forName("x-windows-949"))))
				.containsExactly(new Part("", "똠방각하"));
	}

	@Test
	@DisplayName("HTML: 스크립트와 태그를 빼고 글자만 남긴다")
	void html() {
		String html = "<html><head><style>p { color: red }</style><script>alert('x')</script></head>"
				+ "<body><h1>환불 &amp; 교환</h1><p>7일&nbsp;이내<br>영수증 &#54596;&#xC694;</p></body></html>";

		String text = DocText.extract("page.HTML", html.getBytes(StandardCharsets.UTF_8)).get(0).text();

		assertThat(text).doesNotContain("color").doesNotContain("alert").doesNotContain("<");
		assertThat(Chunker.chunk(text)).containsExactly("환불 & 교환\n7일 이내\n영수증 필요");
	}

	@Test
	@DisplayName("Word: 문단마다 한 줄로, 탭과 특수 문자를 살려 읽는다")
	void docx() throws Exception {
		byte[] file = zip(Map.of("word/document.xml", """
				<w:document><w:body>
				<w:p><w:r><w:t>첫 문단</w:t></w:r><w:r><w:tab/><w:t xml:space="preserve"> 이어서 &amp; 끝</w:t></w:r></w:p>
				<w:p><w:r><w:rPr><w:b/></w:rPr></w:r></w:p>
				<w:p><w:r><w:t>둘째 &lt;문단&gt;</w:t></w:r></w:p>
				</w:body></w:document>""", "word/styles.xml", "<w:t>본문이 아닌 글</w:t>"));

		assertThat(DocText.extract("보고서.docx", file)).containsExactly(new Part("", "첫 문단\t 이어서 & 끝\n둘째 <문단>"));
	}

	@Test
	@DisplayName("PowerPoint: 슬라이드 번호 순서로, 슬라이드마다 따로 읽는다")
	void pptx() throws Exception {
		byte[] file = zip(Map.of("ppt/slides/slide10.xml", "<a:p><a:r><a:t>열째</a:t></a:r></a:p>",
				"ppt/slides/slide2.xml", "<a:p><a:r><a:t>둘째 </a:t></a:r><a:r><a:t>장</a:t></a:r></a:p><a:p><a:r><a:t>내용</a:t></a:r></a:p>",
				"ppt/slides/slide1.xml", "<a:p><a:r><a:t>첫째</a:t></a:r></a:p>", "ppt/notesSlides/notesSlide1.xml",
				"<a:p><a:r><a:t>발표자 메모</a:t></a:r></a:p>"));

		assertThat(DocText.extract("발표.pptx", file)).containsExactly(new Part("슬라이드 1", "첫째"),
				new Part("슬라이드 2", "둘째 장\n내용"), new Part("슬라이드 3", "열째"));
	}

	@Test
	@DisplayName("Excel: 시트마다 따로, 줄마다 칸을 |로 이어 읽는다")
	void xlsx() throws Exception {
		byte[] file = zip(Map.of("xl/sharedStrings.xml",
				"<sst><si><t>이름</t></si><si><r><t>매</t></r><r><t xml:space=\"preserve\">출</t></r></si></sst>",
				"xl/workbook.xml", "<workbook><sheets><sheet name=\"1분기 &amp; 매출\" sheetId=\"1\"/></sheets></workbook>",
				"xl/worksheets/sheet1.xml", """
						<worksheet><sheetData>
						<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
						<row r="2"><c r="A2" t="inlineStr"><is><t>김민수</t></is></c><c r="B2"><v>1200</v></c><c r="C2"/><c r="D2" t="s"><v>9</v></c></row>
						<row r="3"><c r="A3" s="1"/></row>
						</sheetData></worksheet>""",
				"xl/worksheets/sheet2.xml", "<worksheet><sheetData><row><c r=\"A1\"><v>3.5</v></c></row></sheetData></worksheet>"));

		assertThat(DocText.extract("매출.xlsx", file)).containsExactly(new Part("시트 1분기 & 매출", "이름 | 매출\n김민수 | 1200"),
				new Part("시트 2", "3.5"));
	}

	@Test
	@DisplayName("한글(hwpx): 구역 순서대로 이어 읽는다")
	void hwpx() throws Exception {
		byte[] file = zip(Map.of("Contents/section1.xml", "<hp:p><hp:run><hp:t>둘째 구역</hp:t></hp:run></hp:p>",
				"Contents/section0.xml", "<hp:p><hp:run><hp:t>첫 구역</hp:t></hp:run></hp:p><hp:p><hp:run><hp:t>둘째 줄</hp:t></hp:run></hp:p>",
				"Contents/header.xml", "<hp:t>머리말</hp:t>"));

		assertThat(DocText.extract("공문.hwpx", file)).containsExactly(new Part("", "첫 구역\n둘째 줄\n둘째 구역"));
	}

	@Test
	@DisplayName("PDF: 쪽마다 따로 읽는다")
	void pdf() throws Exception {
		List<Part> parts = DocText.extract("policy.pdf", pdf("Refund within 7 days", "Receipt required"));

		assertThat(parts).extracting(Part::label).containsExactly("1쪽", "2쪽");
		assertThat(parts.get(0).text().strip()).isEqualTo("Refund within 7 days");
		assertThat(parts.get(1).text().strip()).isEqualTo("Receipt required");
	}

	@Test
	@DisplayName("읽지 못하는 형식과 깨진 파일은 이유를 알린다")
	void 읽지_못하는_파일() throws Exception {
		byte[] junk = "이것은 문서가 아니다".getBytes(StandardCharsets.UTF_8);

		assertThatThrownBy(() -> DocText.extract("옛.hwp", junk)).isInstanceOf(DocReadException.class)
				.hasMessageContaining("예전 한글 형식(.hwp)은 읽지 못합니다.");
		assertThatThrownBy(() -> DocText.extract("옛.DOC", junk)).isInstanceOf(DocReadException.class)
				.hasMessage("예전 Office 형식(.doc)은 읽지 못합니다. .docx 형식이나 PDF로 저장해 등록하세요.");
		assertThatThrownBy(() -> DocText.extract("사진.png", junk)).isInstanceOf(DocReadException.class)
				.hasMessageStartingWith("지원하지 않는 형식입니다 (.png).");
		assertThatThrownBy(() -> DocText.extract("깨진.docx", junk)).isInstanceOf(DocReadException.class)
				.hasMessage("Word 문서의 본문을 찾지 못했습니다.");
		assertThatThrownBy(() -> DocText.extract("깨진.hwpx", zip(Map.of("a.txt", "x")))).isInstanceOf(DocReadException.class)
				.hasMessage("한글 문서의 본문을 찾지 못했습니다.");
		assertThatThrownBy(() -> DocText.extract("깨진.pdf", junk)).isInstanceOf(DocReadException.class)
				.hasMessageStartingWith("파일을 읽지 못했습니다.");
		// 슬라이드가 없는 PowerPoint는 빈 문서다. (등록할 때 "글자를 찾지 못했습니다"가 된다)
		assertThat(DocText.extract("빈.pptx", zip(Map.of("a.txt", "x")))).isEmpty();
	}
}
