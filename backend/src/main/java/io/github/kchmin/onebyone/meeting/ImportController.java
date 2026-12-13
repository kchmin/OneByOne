package io.github.kchmin.onebyone.meeting;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.realtime.EventHub;
import jakarta.servlet.http.HttpServletRequest;

/** 녹음 파일 가져오기. 기존 앱의 importAudio, getImportState를 대신한다. */
@RestController
public class ImportController {

	private final ImportService service;
	private final EventHub hub;

	public ImportController(ImportService service, EventHub hub) {
		this.service = service;
		this.hub = hub;
	}

	/**
	 * 녹음(또는 영상) 파일 하나를 올려 회의로 등록한다. 본문이 파일 내용이다(크기 제한 없이 디스크로 바로 쓴다).
	 * 받아 적기는 뒤에서 차례로 하고, 진행 상황은 import 이벤트로 알린다.
	 *
	 * @param name         파일 이름
	 * @param lastModified 파일의 수정 시각(ms). 녹음이 끝난 시각으로 본다.
	 */
	@PostMapping("/api/meetings/import")
	@ResponseStatus(HttpStatus.CREATED)
	public Map<String, Integer> importAudio(@RequestParam String name,
			@RequestParam(required = false) Long lastModified, HttpServletRequest request) throws IOException {
		if (lastModified != null && lastModified <= 0) {
			throw new BadRequestException("파일의 수정 시각이 올바르지 않습니다.");
		}
		Integer id = service.accept(name, lastModified == null ? null : Instant.ofEpochMilli(lastModified),
				request.getInputStream());
		hub.publish(MeetingController.CHANGED, Map.of("id", id));
		return Map.of("id", id);
	}

	/** 이 회의의 녹음 파일 처리 상태. 가져온 회의가 아니면(또는 서버를 다시 시작했으면) 비어 있다. */
	@GetMapping("/api/meetings/{id}/import")
	public ImportState state(@PathVariable Integer id) {
		return service.state(id).orElse(null);
	}
}
