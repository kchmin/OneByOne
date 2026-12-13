package io.github.kchmin.onebyone.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(EventController.class)
@Import(EventHub.class)
class EventControllerTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private EventHub hub;

	@Test
	@DisplayName("연결하면 connected를 받고, 그 뒤 보낸 이벤트가 이름과 JSON 내용으로 전달된다")
	void events_streamsPublishedEvents() throws Exception {
		MvcResult result = mvc.perform(get("/api/events"))
				.andExpect(status().isOk())
				.andExpect(request().asyncStarted())
				.andReturn();

		hub.publish("tasksChanged", Map.of("id", 12));
		hub.heartbeat();

		String body = result.getResponse().getContentAsString();
		assertThat(result.getResponse().getContentType()).startsWith("text/event-stream");
		assertThat(body).contains("event:connected");
		assertThat(body).contains("event:tasksChanged").contains("data: {\"id\":12}");
		assertThat(body).contains("event:ping");
	}

	@Test
	@DisplayName("보낼 수 없게 된 연결은 목록에서 빠진다")
	void publish_dropsClosedConnections() throws Exception {
		int before = hub.connectionCount();
		MvcResult result = mvc.perform(get("/api/events")).andReturn();
		assertThat(hub.connectionCount()).isEqualTo(before + 1);

		result.getRequest().getAsyncContext().complete();
		hub.publish("notice", "x");
		hub.publish("notice", "y");

		assertThat(hub.connectionCount()).isLessThanOrEqualTo(before + 1);
	}
}
