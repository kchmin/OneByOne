package io.github.kchmin.onebyone.mail;

import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.kchmin.onebyone.ai.AiCancelledException;
import io.github.kchmin.onebyone.ai.AiService;
import io.github.kchmin.onebyone.ai.Cancel;
import io.github.kchmin.onebyone.ai.GenerateRequest;
import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.realtime.EventHub;

/** 메일 초안을 고른 말투로 다시 쓴다. 기존 앱의 mail.ts와 mail:rewrite, mail:cancel을 옮겼다. */
@Service
public class MailRewriteService {

	/** 쓰는 중인 글을 알린다. (기존 앱의 onMailProgress) */
	public static final String PROGRESS_EVENT = "mailProgress";
	/** 쓰는 중인 글을 화면에 알리는 간격 */
	private static final long EMIT_MS = 150;

	private final AiService ai;
	private final EventHub hub;
	/** 지금 쓰고 있는 것을 멈추는 손잡이. 쓰고 있지 않으면 null */
	private Cancel current;

	public MailRewriteService(AiService ai, EventHub hub) {
		this.ai = ai;
		this.hub = hub;
	}

	/**
	 * 다 쓸 때까지 기다렸다가 쓴 글을 돌려준다. 쓰는 중인 글은 mailProgress 이벤트로 알린다.
	 * 앞서 쓰던 것이 있으면 멈추고 새로 쓴다.
	 *
	 * @return 다듬은 글. 도중에 멈췄으면 null
	 */
	public String rewrite(MailRequest request) {
		String source = request.text() == null ? "" : request.text().strip();
		if (source.isEmpty()) {
			throw new BadRequestException("메일 내용을 입력하세요.");
		}
		String system = MailPrompt.system(request);
		Cancel cancel = new Cancel();
		synchronized (this) {
			if (current != null) {
				current.cancel();
			}
			current = cancel;
		}
		try {
			long[] last = { 0 };
			String text = ai.generate(new GenerateRequest(system, "[원문]\n" + source, full -> {
				long now = System.currentTimeMillis();
				if (now - last[0] < EMIT_MS || cancel.isCancelled()) {
					return;
				}
				last[0] = now;
				hub.publish(PROGRESS_EVENT, Map.of("text", full));
			}, cancel));
			if (cancel.isCancelled()) {
				return null;
			}
			return strip(text == null ? "" : text);
		} catch (AiCancelledException ex) {
			return null;
		} finally {
			synchronized (this) {
				if (current == cancel) {
					current = null;
				}
			}
		}
	}

	/** 쓰고 있는 것을 멈춘다. 쓰고 있지 않으면 아무 일도 없다. */
	public void cancel() {
		Cancel running;
		synchronized (this) {
			running = current;
		}
		if (running != null) {
			running.cancel();
		}
	}

	/** 모델이 글을 코드 블록으로 감쌌으면 벗긴다. */
	static String strip(String text) {
		return text.replaceFirst("(?i)^```[a-z]*\\s*\\n", "").replaceFirst("\\n```\\s*$", "").strip();
	}
}
