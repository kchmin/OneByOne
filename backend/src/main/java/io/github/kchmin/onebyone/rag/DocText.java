package io.github.kchmin.onebyone.rag;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * 문서 파일에서 글을 꺼낸다. 기존 앱 rag.ts의 extract를 옮겼다.
 * Word, Excel, PowerPoint, 한글(hwpx)은 압축을 풀어 XML에서 글자만 모으고, PDF는 PDFBox로 쪽마다 읽는다.
 */
final class DocText {

	/**
	 * 문서의 한 부분.
	 *
	 * @param label 어디에서 나온 글인지: "3쪽", "시트 매출", "슬라이드 2" 등. 나누지 않는 문서는 빈 글자
	 */
	record Part(String label, String text) {
	}

	private static final Set<String> TEXT_TYPES = Set.of(".txt", ".md", ".markdown", ".csv", ".tsv", ".json", ".log",
			".xml", ".yml", ".yaml", ".ini", ".sql");
	/** 압축을 풀었을 때 이보다 크면 읽지 않는다. (작은 파일이 아주 크게 풀리는 것을 막는다) */
	private static final long MAX_UNZIPPED = 300L * 1024 * 1024;

	private static final Pattern HEX_ENTITY = Pattern.compile("&#x([0-9a-fA-F]+);");
	private static final Pattern DEC_ENTITY = Pattern.compile("&#(\\d+);");
	private static final Pattern TEXT_CELL = Pattern.compile("<t(?:\\s[^>]*)?>([^<]*)</t>");
	private static final Pattern SHEET_NAME = Pattern.compile("<sheet\\s[^>]*name=\"([^\"]*)\"");
	private static final Pattern CELL = Pattern.compile("<c\\s([^>]*?)(?:/>|>([\\s\\S]*?)</c>)");
	private static final Pattern CELL_TYPE = Pattern.compile("\\bt=\"([^\"]+)\"");
	private static final Pattern CELL_VALUE = Pattern.compile("<v>([^<]*)</v>");
	private static final Pattern SLIDE = Pattern.compile("^ppt/slides/slide(\\d+)\\.xml$");
	private static final Pattern SECTION = Pattern.compile("^Contents/section(\\d+)\\.xml$");
	private static final Pattern SHEET = Pattern.compile("^xl/worksheets/sheet(\\d+)\\.xml$");

	private DocText() {
	}

	/** 파일 이름의 확장자 (점 포함, 소문자). 없으면 빈 글자 */
	static String extension(String fileName) {
		int dot = fileName.lastIndexOf('.');
		return dot <= 0 ? "" : fileName.substring(dot).toLowerCase(Locale.ROOT);
	}

	/**
	 * @throws DocReadException 읽지 못하는 형식이거나 파일이 깨졌을 때 (메시지를 사용자에게 보여 준다)
	 */
	static List<Part> extract(String fileName, byte[] data) {
		String ext = extension(fileName);
		if (ext.equals(".hwp")) {
			throw new DocReadException("예전 한글 형식(.hwp)은 읽지 못합니다. 한글에서 \"다른 이름으로 저장 → HWPX\"나 PDF로 저장해 등록하세요.");
		}
		if (ext.equals(".doc") || ext.equals(".xls") || ext.equals(".ppt")) {
			throw new DocReadException("예전 Office 형식(" + ext + ")은 읽지 못합니다. " + ext + "x 형식이나 PDF로 저장해 등록하세요.");
		}
		try {
			return switch (ext) {
				case ".pdf" -> fromPdf(data);
				case ".docx" -> fromDocx(data);
				case ".xlsx" -> fromXlsx(data);
				case ".pptx" -> fromPptx(data);
				case ".hwpx" -> fromHwpx(data);
				case ".html", ".htm" -> List.of(new Part("", fromHtml(decodeText(data))));
				default -> {
					if (TEXT_TYPES.contains(ext) || ext.isEmpty()) {
						yield List.of(new Part("", decodeText(data)));
					}
					throw new DocReadException("지원하지 않는 형식입니다 (" + ext
							+ "). PDF, Word, Excel, PowerPoint, 한글(hwpx), 텍스트 파일을 등록할 수 있습니다.");
				}
			};
		} catch (IOException ex) {
			throw new DocReadException("파일을 읽지 못했습니다. 파일이 깨졌거나 암호가 걸려 있는지 확인하세요.");
		}
	}

	static String decodeXml(String text) {
		String out = text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'");
		out = HEX_ENTITY.matcher(out).replaceAll(m -> Matcher.quoteReplacement(codePoint(m.group(1), 16)));
		out = DEC_ENTITY.matcher(out).replaceAll(m -> Matcher.quoteReplacement(codePoint(m.group(1), 10)));
		return out.replace("&amp;", "&");
	}

	private static String codePoint(String digits, int radix) {
		try {
			int code = Integer.parseInt(digits, radix);
			return Character.isValidCodePoint(code) ? new String(Character.toChars(code)) : "";
		} catch (NumberFormatException ex) {
			return "";
		}
	}

	/** XML에서 문단 끝 태그로 줄을 나누고, 글 태그 안의 글자만 모은다. */
	private static String xmlParagraphs(String xml, String paragraphEnd, String textTag) {
		Pattern pick = Pattern.compile("<" + textTag + "(?:\\s[^>]*)?>([^<]*)</" + textTag + ">");
		List<String> lines = new ArrayList<>();
		for (String paragraph : xml.split(Pattern.quote(paragraphEnd), -1)) {
			StringBuilder line = new StringBuilder();
			Matcher m = pick.matcher(paragraph);
			while (m.find()) {
				line.append(decodeXml(m.group(1)));
			}
			if (!Chunker.trim(line.toString()).isEmpty()) {
				lines.add(line.toString());
			}
		}
		return String.join("\n", lines);
	}

	/** 이름이 pattern에 맞는 파일을 그 안의 번호 순서로 */
	private static List<String> numbered(Map<String, String> files, Pattern pattern) {
		return files.keySet().stream().filter(name -> pattern.matcher(name).find())
				.sorted(Comparator.comparingLong(name -> {
					Matcher m = pattern.matcher(name);
					return m.find() ? Long.parseLong(m.group(1)) : 0;
				})).toList();
	}

	private static Map<String, String> readZip(byte[] data, Predicate<String> wanted) throws IOException {
		Map<String, String> files = new LinkedHashMap<>();
		long total = 0;
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
			for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
				if (entry.isDirectory() || !wanted.test(entry.getName())) {
					continue;
				}
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				byte[] buffer = new byte[64 * 1024];
				for (int read = zip.read(buffer); read >= 0; read = zip.read(buffer)) {
					total += read;
					if (total > MAX_UNZIPPED) {
						throw new DocReadException("문서가 너무 커서 읽지 못합니다.");
					}
					out.write(buffer, 0, read);
				}
				files.put(entry.getName(), out.toString(StandardCharsets.UTF_8));
			}
		}
		return files;
	}

	private static List<Part> fromDocx(byte[] data) throws IOException {
		String xml = readZip(data, name -> name.equals("word/document.xml")).get("word/document.xml");
		if (xml == null) {
			throw new DocReadException("Word 문서의 본문을 찾지 못했습니다.");
		}
		return List.of(new Part("", xmlParagraphs(xml.replace("<w:tab/>", "<w:t>\t</w:t>"), "</w:p>", "w:t")));
	}

	private static List<Part> fromPptx(byte[] data) throws IOException {
		Map<String, String> files = readZip(data, name -> SLIDE.matcher(name).matches());
		List<String> names = numbered(files, SLIDE);
		List<Part> parts = new ArrayList<>();
		for (int i = 0; i < names.size(); i++) {
			parts.add(new Part("슬라이드 " + (i + 1), xmlParagraphs(files.get(names.get(i)), "</a:p>", "a:t")));
		}
		return parts;
	}

	private static List<Part> fromHwpx(byte[] data) throws IOException {
		Map<String, String> files = readZip(data, name -> SECTION.matcher(name).matches());
		List<String> names = numbered(files, SECTION);
		if (names.isEmpty()) {
			throw new DocReadException("한글 문서의 본문을 찾지 못했습니다.");
		}
		return List.of(new Part("", names.stream().map(name -> xmlParagraphs(files.get(name), "</hp:p>", "hp:t"))
				.collect(Collectors.joining("\n"))));
	}

	private static String cellTexts(String xml) {
		StringBuilder out = new StringBuilder();
		Matcher m = TEXT_CELL.matcher(xml);
		while (m.find()) {
			out.append(decodeXml(m.group(1)));
		}
		return out.toString();
	}

	private static List<Part> fromXlsx(byte[] data) throws IOException {
		Map<String, String> files = readZip(data, name -> name.equals("xl/sharedStrings.xml")
				|| name.equals("xl/workbook.xml") || SHEET.matcher(name).matches());
		String[] items = files.getOrDefault("xl/sharedStrings.xml", "").split("</si>", -1);
		List<String> shared = new ArrayList<>();
		for (int i = 0; i < items.length - 1; i++) {
			shared.add(cellTexts(items[i]));
		}
		List<String> sheetNames = new ArrayList<>();
		Matcher sheet = SHEET_NAME.matcher(files.getOrDefault("xl/workbook.xml", ""));
		while (sheet.find()) {
			sheetNames.add(decodeXml(sheet.group(1)));
		}
		List<String> names = numbered(files, SHEET);
		List<Part> parts = new ArrayList<>();
		for (int i = 0; i < names.size(); i++) {
			List<String> rows = new ArrayList<>();
			for (String row : files.get(names.get(i)).split("</row>", -1)) {
				List<String> cells = new ArrayList<>();
				Matcher cell = CELL.matcher(row);
				while (cell.find()) {
					String body = cell.group(2) == null ? "" : cell.group(2);
					Matcher typeMatch = CELL_TYPE.matcher(cell.group(1));
					String type = typeMatch.find() ? typeMatch.group(1) : null;
					String text;
					if ("inlineStr".equals(type)) {
						text = cellTexts(body);
					} else {
						Matcher valueMatch = CELL_VALUE.matcher(body);
						String value = valueMatch.find() ? valueMatch.group(1) : "";
						text = "s".equals(type) ? sharedAt(shared, value) : decodeXml(value);
					}
					if (!Chunker.trim(text).isEmpty()) {
						cells.add(text);
					}
				}
				String line = String.join(" | ", cells);
				if (!Chunker.trim(line).isEmpty()) {
					rows.add(line);
				}
			}
			parts.add(new Part("시트 " + (i < sheetNames.size() ? sheetNames.get(i) : String.valueOf(i + 1)),
					String.join("\n", rows)));
		}
		return parts;
	}

	private static String sharedAt(List<String> shared, String index) {
		try {
			int at = Integer.parseInt(index.strip());
			return at >= 0 && at < shared.size() ? shared.get(at) : "";
		} catch (NumberFormatException ex) {
			return "";
		}
	}

	private static List<Part> fromPdf(byte[] data) throws IOException {
		try (PDDocument pdf = Loader.loadPDF(data)) {
			PDFTextStripper stripper = new PDFTextStripper();
			List<Part> parts = new ArrayList<>();
			for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
				stripper.setStartPage(page);
				stripper.setEndPage(page);
				parts.add(new Part(page + "쪽", stripper.getText(pdf)));
			}
			return parts;
		}
	}

	/** 글 파일은 UTF-8로 읽고, 아니면 예전 한글 Windows 인코딩(EUC-KR)이나 UTF-16으로 읽는다. */
	static String decodeText(byte[] data) {
		if (data.length >= 2 && (data[0] & 0xff) == 0xff && (data[1] & 0xff) == 0xfe) {
			return new String(data, 2, data.length - 2, StandardCharsets.UTF_16LE);
		}
		if (data.length >= 2 && (data[0] & 0xff) == 0xfe && (data[1] & 0xff) == 0xff) {
			return new String(data, 2, data.length - 2, StandardCharsets.UTF_16BE);
		}
		try {
			String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
					.onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();
			return text.startsWith("\uFEFF") ? text.substring(1) : text;
		} catch (CharacterCodingException ex) {
			return new String(data, korean());
		}
	}

	/** 한글 Windows의 인코딩. 브라우저가 "euc-kr"이라고 부르는 것과 같은 것(MS949)을 쓴다. */
	private static Charset korean() {
		return Charset.isSupported("x-windows-949") ? Charset.forName("x-windows-949") : Charset.forName("EUC-KR");
	}

	static String fromHtml(String html) {
		String text = html.replaceAll("(?is)<(script|style).*?</\\1>", " ")
				.replaceAll("(?i)</(p|div|li|tr|h\\d|br)>|<br\\s*/?>", "\n").replaceAll("<[^>]+>", " ");
		return decodeXml(text).replace("&nbsp;", " ");
	}
}
