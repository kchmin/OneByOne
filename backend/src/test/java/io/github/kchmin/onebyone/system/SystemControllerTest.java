package io.github.kchmin.onebyone.system;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class SystemControllerTest {

	@Autowired
	private MockMvc mvc;

	@Test
	@DisplayName("상태 확인 API는 ok를 돌려준다")
	void health_returnsOk() throws Exception {
		mvc.perform(get("/api/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ok"))
				.andExpect(jsonPath("$.time").isNotEmpty());
	}

	@Test
	@DisplayName("없는 주소는 공통 오류 형식으로 404를 돌려준다")
	void unknownPath_returnsApiError() throws Exception {
		mvc.perform(get("/api/no-such-thing"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("not_found"))
				.andExpect(jsonPath("$.message").isNotEmpty());
	}

	@Test
	@DisplayName("허용한 주소의 화면만 API를 부를 수 있다")
	void cors_allowsConfiguredOriginOnly() throws Exception {
		mvc.perform(options("/api/health")
				.header("Origin", "http://localhost:5173")
				.header("Access-Control-Request-Method", "GET"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));

		mvc.perform(options("/api/health")
				.header("Origin", "http://example.com")
				.header("Access-Control-Request-Method", "GET"))
				.andExpect(status().isForbidden());
	}
}
