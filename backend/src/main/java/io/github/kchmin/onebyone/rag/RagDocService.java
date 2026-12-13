package io.github.kchmin.onebyone.rag;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.common.Patch;

/**
 * 문서 Q&A의 문서 관리: 등록, 고치기, 삭제. 기존 앱 rag.ts의 문서 관리 부분을 옮겼다.
 * 기존 앱이 등록한 문서(rag_docs, rag_chunks)를 그대로 쓴다.
 */
@Service
public class RagDocService {

	private static final String DOC_SELECT = "select d.*, (select count(*) from rag_chunks c where c.doc_id = d.id) as chunks from rag_docs d";
	private static final RowMapper<RagDocResponse> DOC = (row, index) -> new RagDocResponse(row.getInt("id"),
			row.getString("title"), row.getString("category"), baseName(row.getString("source_path")),
			row.getInt("chars"), row.getInt("chunks"), row.getTimestamp("created_at").toInstant());

	private static final Logger log = LoggerFactory.getLogger(RagDocService.class);

	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	public RagDocService(JdbcTemplate jdbc, TransactionTemplate transaction) {
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	/** 분류와 그 분류의 문서 수 */
	public record Category(String name, int docs) {
	}

	public List<RagDocResponse> list() {
		return jdbc.query(DOC_SELECT + " order by d.created_at desc, d.id desc", DOC);
	}

	public RagDocResponse get(Integer id) {
		return jdbc.query(DOC_SELECT + " where d.id = ?", DOC, id).stream().findFirst()
				.orElseThrow(() -> new NotFoundException("문서", id));
	}

	public List<Category> categories() {
		return jdbc.query("select category, count(*) as docs from rag_docs group by category order by category",
				(row, index) -> new Category(row.getString("category"), row.getInt("docs")));
	}

	/** 올린 파일들을 읽어 같은 분류로 등록한다. 읽지 못한 파일은 이유와 함께 돌려준다. */
	public RagAddResult addFiles(List<MultipartFile> files, String category) {
		List<RagDocResponse> added = new ArrayList<>();
		List<RagAddResult.Failed> failed = new ArrayList<>();
		for (MultipartFile file : files) {
			String name = baseName(file.getOriginalFilename() == null ? "" : file.getOriginalFilename());
			if (name.isBlank()) {
				name = "이름 없는 파일";
			}
			try {
				added.add(store(name, category, name, DocText.extract(name, file.getBytes())));
			} catch (DocReadException ex) {
				failed.add(new RagAddResult.Failed(name, ex.getMessage()));
			} catch (IOException | RuntimeException ex) {
				log.warn("문서 등록 실패 ({}): {}", name, ex.toString());
				failed.add(new RagAddResult.Failed(name, "파일을 읽지 못했습니다. 파일이 깨졌거나 암호가 걸려 있는지 확인하세요."));
			}
		}
		return new RagAddResult(added, failed);
	}

	/** 직접 적은 글을 문서로 등록한다. 제목을 비우면 첫 줄을 쓴다. */
	public RagDocResponse addText(String title, String text, String category) {
		String body = text == null ? "" : text;
		if (body.isBlank()) {
			throw new BadRequestException("내용을 적어 주세요.");
		}
		String name = title == null ? "" : Chunker.trim(title);
		if (name.isEmpty()) {
			String firstLine = Chunker.trim(body).split("\n", -1)[0];
			name = firstLine.substring(0, Math.min(40, firstLine.length()));
		}
		try {
			return store(name, category, "", List.of(new DocText.Part("", body)));
		} catch (DocReadException ex) {
			throw new BadRequestException(ex.getMessage());
		}
	}

	private RagDocResponse store(String title, String category, String sourcePath, List<DocText.Part> parts) {
		record Piece(String label, String text) {
		}
		List<Piece> pieces = parts.stream()
				.flatMap(part -> Chunker.chunk(part.text()).stream().map(text -> new Piece(part.label(), text)))
				.toList();
		if (pieces.isEmpty()) {
			throw new DocReadException("문서에서 글자를 찾지 못했습니다. 스캔한 이미지로만 된 문서는 읽지 못합니다.");
		}
		Integer id = transaction.execute(status -> {
			Integer docId = jdbc.queryForObject(
					"insert into rag_docs (title, category, source_path, chars) values (?, ?, ?, ?) returning id",
					Integer.class, title, category == null ? "" : Chunker.trim(category), sourcePath,
					pieces.stream().mapToInt(piece -> piece.text().length()).sum());
			List<Object[]> rows = new ArrayList<>();
			for (int i = 0; i < pieces.size(); i++) {
				// PostgreSQL은 글자에 0번 문자를 넣지 못한다.
				rows.add(new Object[] { docId, i, pieces.get(i).label(), pieces.get(i).text().replace("\u0000", "") });
			}
			jdbc.batchUpdate("insert into rag_chunks (doc_id, seq, label, text) values (?, ?, ?, ?)", rows);
			return docId;
		});
		return get(id);
	}

	/** 제목과 분류를 고친다. 보내지 않은 것은 그대로 두고, 제목을 비우면 그대로 둔다. */
	public RagDocResponse update(Integer id, Patch patch) {
		RagDocResponse current = get(id);
		String title = patch.text("title") == null ? "" : Chunker.trim(patch.text("title"));
		String category = patch.has("category")
				? (patch.text("category") == null ? "" : Chunker.trim(patch.text("category")))
				: current.category();
		jdbc.update("update rag_docs set title = ?, category = ? where id = ?", title.isEmpty() ? current.title() : title,
				category, id);
		return get(id);
	}

	/** 문서를 목록에서 지운다. 대목도 함께 지워진다. */
	public void delete(Integer id) {
		get(id);
		jdbc.update("delete from rag_docs where id = ?", id);
	}

	/** 경로에서 파일 이름만 */
	static String baseName(String path) {
		return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
	}
}
