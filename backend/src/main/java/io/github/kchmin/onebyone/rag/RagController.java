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
 * 문서 Q&A API. 기존 앱의 ragDocs, ragCategories, ragAddFiles, ragAddText, ragUpdateDoc, ragDeleteDoc과
 * ragBuiltins, ragMessages, ragClear, ragAsk, ragCancel을 대신한다.
 * 기존 앱은 PC의 파일을 골라 읽었지만, 웹에서는 파일을 올린다.
 */
@RestController
@RequestMapping("/api/rag")
public class RagController {

	/** 문서가 등록되거나 바뀌거나 지워지면 알린다. */
	public static final String CHANGED = "ragDocsChanged";

	private final RagDocService docs;
	private final RagSearch search;
	private final RagChatService chat;
	private final EventHub hub;

	public RagController(RagDocService docs, RagSearch search, RagChatService chat, EventHub hub) {
		this.docs = docs;
		this.search = search;
		this.chat = chat;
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

	/** 따로 등록하지 않아도 검색되는 회의록과 메모의 수 */
	@GetMapping("/builtins")
	public RagSearch.Builtins builtins() {
		return search.builtins();
	}

	/** 분류의 대화 기록. 분류를 주지 않으면 전체("*")의 대화다. */
	@GetMapping("/messages")
	public List<RagMessageResponse> messages(@RequestParam(defaultValue = RagSearch.ALL) String category) {
		return chat.messages(category);
	}

	/** 분류의 대화 기록을 지운다. */
	@DeleteMapping("/messages")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void clear(@RequestParam(defaultValue = RagSearch.ALL) String category) {
		chat.clear(category);
	}

	/**
	 * @param messages  저장한 질문과 답. 도중에 멈췄으면 빈 목록
	 * @param cancelled 도중에 멈췄는지 (다른 질문이 새로 시작해서 멈춘 것도 포함)
	 */
	public record AskResponse(List<RagMessageResponse> messages, boolean cancelled) {
	}

	/**
	 * 분류의 문서에서 근거를 찾아 질문에 답한다. 다 쓸 때까지 기다린다. 쓰는 중인 답은 ragProgress 이벤트로 온다.
	 * 모델을 부르지 못하면 이유를 400으로 알린다.
	 */
	@PostMapping("/ask")
	public AskResponse ask(@RequestBody(required = false) JsonNode body) {
		Patch patch = new Patch(body);
		List<RagMessageResponse> added = chat.ask(Optional.ofNullable(patch.text("category")).orElse(RagSearch.ALL),
				patch.text("question"));
		return new AskResponse(added == null ? List.of() : added, added == null);
	}

	/** 쓰고 있는 답을 멈춘다. */
	@PostMapping("/cancel")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void cancel() {
		chat.cancel();
	}
}
