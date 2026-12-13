package io.github.kchmin.onebyone.rag;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 질문과 관련 있는 대목 찾기. 기존 앱 rag.ts의 tokens, search를 옮겼다.
 * 검색은 이 서버 안에서 한다(글자 묶음 기준 BM25). 찾은 대목과 질문만 글쓰기 모델에 보낸다.
 */
@Service
public class RagSearch {

	/** 모든 분류를 뜻하는 값 */
	public static final String ALL = "*";
	/** 따로 등록하지 않아도 자동으로 검색되는 것: 회의록과 메모 */
	public static final String MEETINGS = "@meetings";
	public static final String MEMOS = "@memos";
	/** 질문 하나에 근거로 넘기는 대목 수 */
	static final int TOP_K = 6;

	private static final Pattern WORD = Pattern.compile("[a-z0-9]+|[가-힣]+");
	private static final double K1 = 1.4;
	private static final double B = 0.75;

	/** 대목 하나의 낱말 수 */
	record Indexed(String title, Map<String, Integer> counts, int length) {
	}

	/** 검색 대상 대목 하나. id가 0보다 작으면 회의록이나 메모에서 그때그때 만든 대목이다. */
	record Row(int id, int docId, String label, String text, String title, String kind, Integer ref) {
	}

	private final JdbcTemplate jdbc;
	/** 대목별 낱말 수. 대목은 바뀌지 않으므로 한 번 센 것을 계속 쓴다. (제목이 바뀌면 다시 센다) */
	private final Map<Integer, Indexed> index = new ConcurrentHashMap<>();

	public RagSearch(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** 자동으로 검색 대상에 들어가는 회의록과 메모의 수 */
	public record Builtins(int meetings, int memos) {
	}

	public Builtins builtins() {
		return jdbc.queryForObject("""
				select (select count(*) from meetings where btrim(minutes) <> '') as meetings,
				       (select count(*) from memos where btrim(content) <> '') as memos""",
				(row, i) -> new Builtins(row.getInt("meetings"), row.getInt("memos")));
	}

	/** 검색용 낱말: 영문·숫자는 단어 그대로, 한글은 두 글자씩 묶는다 (조사가 붙어도 걸리게). */
	static List<String> tokens(String text) {
		List<String> out = new ArrayList<>();
		Matcher match = WORD.matcher(text.toLowerCase(Locale.ROOT));
		while (match.find()) {
			String word = match.group();
			if (word.charAt(0) < '가') {
				if (word.length() > 1 || Character.isDigit(word.charAt(0))) {
					out.add(word);
				}
			} else if (word.length() == 1) {
				out.add(word);
			} else {
				for (int i = 0; i < word.length() - 1; i++) {
					out.add(word.substring(i, i + 2));
				}
			}
		}
		return out;
	}

	/** 분류(ALL이면 전체) 안에서 질문과 가장 관련 있는 대목을 찾는다. */
	public List<RagSource> search(String category, String query) {
		List<String> terms = List.copyOf(new LinkedHashSet<>(tokens(query)));
		if (terms.isEmpty()) {
			return List.of();
		}
		return rank(rows(category), terms, index);
	}

	private List<Row> rows(String category) {
		List<Row> rows = new ArrayList<>();
		boolean isAll = ALL.equals(category);
		if (!MEETINGS.equals(category) && !MEMOS.equals(category)) {
			String sql = "select c.id, c.doc_id, c.label, c.text, d.title from rag_chunks c join rag_docs d on d.id = c.doc_id"
					+ (isAll ? "" : " where d.category = ?") + " order by c.id";
			Object[] args = isAll ? new Object[0] : new Object[] { category };
			rows.addAll(jdbc.query(sql, (row, i) -> new Row(row.getInt("id"), row.getInt("doc_id"),
					row.getString("label"), row.getString("text"), row.getString("title"), "doc", null), args));
		}
		// 회의록과 메모는 내용이 수시로 바뀌므로 찾을 때마다 지금 내용을 읽어 대목으로 나눈다.
		int[] synthetic = { -1 };
		if (isAll || MEETINGS.equals(category)) {
			ZoneId zone = ZoneId.systemDefault();
			jdbc.query("select id, title, started_at, minutes from meetings where btrim(minutes) <> '' order by id", row -> {
				ZonedDateTime at = row.getTimestamp("started_at").toInstant().atZone(zone);
				String day = at.getYear() + "." + at.getMonthValue() + "." + at.getDayOfMonth();
				for (String text : Chunker.chunk(row.getString("minutes"))) {
					rows.add(new Row(synthetic[0]--, 0, day, text, "회의: " + row.getString("title"), "meeting",
							row.getInt("id")));
				}
			});
		}
		if (isAll || MEMOS.equals(category)) {
			jdbc.query("select id, content from memos where btrim(content) <> '' order by id", row -> {
				String plain = Chunker.trim(DocText.fromHtml(row.getString("content")));
				if (plain.isEmpty()) {
					return;
				}
				String firstLine = Chunker.trim(plain.split("\n", -1)[0]);
				String title = "메모: " + firstLine.substring(0, Math.min(30, firstLine.length()));
				for (String text : Chunker.chunk(plain)) {
					rows.add(new Row(synthetic[0]--, 0, "", text, title, "memo", row.getInt("id")));
				}
			});
		}
		return rows;
	}

	/** 낱말이 얼마나 자주, 얼마나 드물게 나오는지로 점수를 매겨(BM25) 잘 맞는 대목부터 고른다. */
	static List<RagSource> rank(List<Row> rows, List<String> terms, Map<Integer, Indexed> index) {
		if (rows.isEmpty()) {
			return List.of();
		}
		record Entry(Row row, Indexed indexed) {
		}
		record Scored(Row row, double score) {
		}
		Map<String, Integer> df = new HashMap<>();
		long totalLength = 0;
		List<Entry> docs = new ArrayList<>();
		for (Row row : rows) {
			// 등록한 문서의 대목만 세어 둔 것을 다시 쓴다 (회의록·메모는 매번 새로 센다).
			Indexed entry = row.id() > 0 ? index.get(row.id()) : null;
			if (entry == null || !entry.title().equals(row.title())) {
				Map<String, Integer> counts = new HashMap<>();
				// 문서 제목도 함께 검색되게 한다.
				List<String> list = tokens(row.title() + " " + row.text());
				for (String token : list) {
					counts.merge(token, 1, Integer::sum);
				}
				entry = new Indexed(row.title(), counts, list.size());
				if (row.id() > 0) {
					index.put(row.id(), entry);
				}
			}
			totalLength += entry.length();
			for (String term : terms) {
				if (entry.counts().containsKey(term)) {
					df.merge(term, 1, Integer::sum);
				}
			}
			docs.add(new Entry(row, entry));
		}
		int n = docs.size();
		double average = totalLength == 0 ? 1 : (double) totalLength / n;
		List<Scored> scored = new ArrayList<>();
		for (Entry doc : docs) {
			double score = 0;
			for (String term : terms) {
				Integer tf = doc.indexed().counts().get(term);
				if (tf == null) {
					continue;
				}
				int found = df.get(term);
				double idf = Math.log(1 + (n - found + 0.5) / (found + 0.5));
				score += (idf * tf * (K1 + 1)) / (tf + K1 * (1 - B + (B * doc.indexed().length()) / average));
			}
			if (score > 0) {
				scored.add(new Scored(doc.row(), score));
			}
		}
		if (scored.isEmpty()) {
			return List.of();
		}
		scored.sort((a, b) -> Double.compare(b.score(), a.score()));
		// 가장 잘 맞는 대목에 한참 못 미치는 것은 버린다.
		double floor = scored.get(0).score() * 0.3;
		List<RagSource> sources = new ArrayList<>();
		for (Scored s : scored) {
			if (s.score() < floor || sources.size() >= TOP_K) {
				break;
			}
			Row row = s.row();
			sources.add(new RagSource(sources.size() + 1, row.docId(), row.kind(), row.ref(), row.title(), row.label(),
					row.text()));
		}
		return sources;
	}
}
