package io.github.kchmin.onebyone.report;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.BadRequestException;

/** 업무 보고서 API. 기존 앱의 buildReport, polishReport를 대신한다. (파일로 저장은 화면이 내려받기로 한다) */
@RestController
public class ReportController {

	private final ReportService service;

	public ReportController(ReportService service) {
		this.service = service;
	}

	/** @param text 보고서 (마크다운) */
	public record ReportResponse(String text) {
	}

	/** @param draft 다듬을 초안 */
	public record PolishRequest(String draft) {
	}

	/**
	 * 기간 동안의 업무를 모은 보고서 초안.
	 *
	 * @param from  첫날 (yyyy-MM-dd)
	 * @param to    마지막 날 (yyyy-MM-dd)
	 * @param title 보고서 제목
	 */
	@GetMapping("/api/report")
	public ReportResponse build(@RequestParam(required = false) String from,
			@RequestParam(required = false) String to,
			@RequestParam(defaultValue = "업무 보고") String title) {
		return new ReportResponse(service.build(day(from), day(to), title.isBlank() ? "업무 보고" : title.strip()));
	}

	/** 초안을 보고서 문체로 다듬는다. 다 쓸 때까지 기다린다. 쓰는 중인 글은 reportProgress 이벤트로 온다. */
	@PostMapping("/api/report/polish")
	public ReportResponse polish(@RequestBody PolishRequest request) {
		return new ReportResponse(service.polish(request.draft()));
	}

	private static LocalDate day(String text) {
		try {
			return LocalDate.parse(String.valueOf(text));
		} catch (DateTimeParseException ex) {
			throw new BadRequestException("기간을 다시 골라 주세요.");
		}
	}
}
