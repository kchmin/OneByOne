package io.github.kchmin.onebyone.system;

import java.time.Instant;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 서버가 떠 있는지 확인하는 API */
@RestController
@RequestMapping("/api")
public class SystemController {

	public record Health(String status, Instant time) {
	}

	@GetMapping("/health")
	public Health health() {
		return new Health("ok", Instant.now());
	}
}
