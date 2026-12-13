package io.github.kchmin.onebyone.rag;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import io.github.kchmin.onebyone.common.Patch;
import io.github.kchmin.onebyone.realtime.EventHub;
import tools.jackson.databind.JsonNode;

/**
 * 문서 Q&A의 문서 API. 기존 앱의 ragDocs, ragCategories, ragAddFiles, ragAddText, ragUpdateDoc, ragDeleteDoc을 대신한다.
 * 기존 앱은 PC의 파일을 골라 읽었지만, 웹에서는 파일을 올린다.
 */
@RestController
@RequestMapping("/api/rag")
public class RagController {

	/** 문서가 등록되거나 바뀌거나 지워지면 알린다. */
	public static final String CHANGED = "ragDocsChanged";

	private final RagDocService docs;
	private final EventHub hub;

	public RagController(RagDocService docs, EventHub hub) {
		this.docs = docs;
		this.hub = hub;
	}

	@GetMapping("/docs")
	public List<RagDocResponse> list() {
		return docs.list();
	}

	@GetMapping("/categories")
	public List<RagDocService.Category> categories() {
		return docs.categories();
	}

	/** 파일을 올려 같은 분류로 등록한다. 읽지 못한 파일이 있어도 나머지는 등록하고, 읽지 못한 이유를 함께 돌려준다. */
	@PostMapping(path = "/docs/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public RagAddResult addFiles(@RequestParam("files") List<MultipartFile> files,
			@RequestParam(defaultValue = "") String category) {
		RagAddResult result = docs.addFiles(files, category);
		if (!result.added().isEmpty()) {
			hub.publish(CHANGED, Map.of());
		}
		return result;
	}

	/** 직접 적은 글을 문서로 등록한다. */
	@PostMapping("/docs/text")
	@ResponseStatus(HttpStatus.CREATED)
	public RagDocResponse addText(@RequestBody(required = false) JsonNode body) {
		Patch patch = new Patch(body);
		RagDocResponse doc = docs.addText(patch.text("title"), patch.text("text"),
				Optional.ofNullable(patch.text("category")).orElse(""));
		hub.publish(CHANGED, Map.of());
		return doc;
	}

	/** 제목과 분류를 고친다. */
	@PatchMapping("/docs/{id}")
	public RagDocResponse update(@PathVariable Integer id, @RequestBody(required = false) JsonNode body) {
		RagDocResponse doc = docs.update(id, new Patch(body));
		hub.publish(CHANGED, Map.of());
		return doc;
	}

	/** 문서를 목록에서 지운다. */
	@DeleteMapping("/docs/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Integer id) {
		docs.delete(id);
		hub.publish(CHANGED, Map.of());
	}
}
