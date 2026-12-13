package io.github.kchmin.onebyone.search;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 전체 검색 API. 기존 앱의 search를 대신한다. */
@RestController
@RequestMapping("/api/search")
public class SearchController {

	private final SearchService service;

	public SearchController(SearchService service) {
		this.service = service;
	}

	/** 찾을 말이 비어 있으면 빈 목록을 돌려준다. */
	@GetMapping
	public List<SearchResult> search(@RequestParam(name = "q", required = false) String query) {
		return service.search(query);
	}
}
