package io.github.kchmin.onebyone.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.mail.MailController;
import io.github.kchmin.onebyone.mail.MailRewriteService;
import io.github.kchmin.onebyone.realtime.EventHub;

/** 화면 파일 내주기와, 이 PC의 이 앱 화면만 쓰게 막는 것을 확인한다. DB는 쓰지 않는다. */
@WebMvcTest(MailController.class)
@Import({ MailRewriteService.class, EventHub.class, SpaConfig.class, LocalOnlyFilter.class, WebConfig.class })
class WebServingTest {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private AiService ai;

	@Test
	@DisplayName("화면의 주소에는 index.html을 내주고 담아 두지 않게 한다")
	void spa() throws Exception {
		for (String path : new String[] { "/index.html", "/meetings/12", "/rag", "/scrum" }) {
			mvc.perform(get(path)).andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("test-index")))
					.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"));
		}
	}

	@Test
	@DisplayName("빌드한 파일은 오래 담아 두게 하고, 없는 파일에는 화면을 내주지 않는다")
	void assets() throws Exception {
		String cache = mvc.perform(get("/assets/app-abc123.js")).andExpect(status().isOk())
				.andExpect(content().string("console.log(\"test-asset\")")).andReturn().getResponse()
				.getHeader(HttpHeaders.CACHE_CONTROL);
		assertThat(cache).contains("max-age=31536000").contains("immutable");
		mvc.perform(get("/assets/missing.js")).andExpect(status().isNotFound());
		mvc.perform(get("/missing.png")).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("없는 API 주소에는 화면이 아니라 오류를 돌려준다")
	void api() throws Exception {
		mvc.perform(get("/api/no-such-thing")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("not_found"));
		mvc.perform(get("/api")).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("이 PC를 가리키는 이름으로 온 요청만 받는다")
	void host() throws Exception {
		for (String host : new String[] { "localhost:8080", "127.0.0.1:8080", "LOCALHOST", "[::1]:8080" }) {
			mvc.perform(post("/api/mail/cancel").header(HttpHeaders.HOST, host)).andExpect(status().isNoContent());
		}
		for (String host : new String[] { "evil.example.com", "evil.example.com:8080", "localhost.evil.example.com",
				"192.168.0.10:8080" }) {
			mvc.perform(post("/api/mail/cancel").header(HttpHeaders.HOST, host)).andExpect(status().isForbidden())
					.andExpect(jsonPath("$.code").value("forbidden"));
			mvc.perform(get("/rag").header(HttpHeaders.HOST, host)).andExpect(status().isForbidden());
		}
	}

	@Test
	@DisplayName("다른 주소의 화면이 보낸 요청은 거절한다. 같은 주소와 개발 서버는 받는다")
	void origin() throws Exception {
		mvc.perform(post("/api/mail/cancel").header(HttpHeaders.HOST, "localhost:8080").header(HttpHeaders.ORIGIN,
				"http://localhost:8080")).andExpect(status().isNoContent());
		mvc.perform(post("/api/mail/cancel").header(HttpHeaders.HOST, "127.0.0.1:8080").header(HttpHeaders.ORIGIN,
				"http://127.0.0.1:8080")).andExpect(status().isNoContent());
		mvc.perform(post("/api/mail/cancel").header(HttpHeaders.HOST, "localhost:8080").header(HttpHeaders.ORIGIN,
				"http://localhost:5173")).andExpect(status().isNoContent());
		for (String origin : new String[] { "https://evil.example.com", "http://localhost:9999", "http://127.0.0.1:8080",
				"null", "not a url" }) {
			mvc.perform(post("/api/mail/cancel").header(HttpHeaders.HOST, "localhost:8080").header(HttpHeaders.ORIGIN, origin))
					.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("forbidden"));
		}
	}
}
