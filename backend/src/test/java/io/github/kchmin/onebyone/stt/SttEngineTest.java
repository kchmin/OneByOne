package io.github.kchmin.onebyone.stt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.kchmin.onebyone.realtime.EventHub;

/** 엔진이 없을 때의 동작. 실제 엔진은 여기서 띄우지 않는다. */
class SttEngineTest {

	@TempDir
	Path dir;

	@Test
	@DisplayName("엔진이 설치돼 있지 않으면 이유와 폴더를 알려 주고 상태가 error가 된다")
	void start_엔진_없음() {
		SttEngine engine = new SttEngine(dir.toString(), dir.resolve("data").toString(), new EventHub());
		assertThat(engine.status().state()).isEqualTo("stopped");

		assertThatThrownBy(() -> engine.start("ko")).isInstanceOf(SttException.class)
				.hasMessageContaining("음성 인식 엔진이 없습니다").hasMessageContaining(dir.resolve("whisper").toString());
		assertThat(engine.status().state()).isEqualTo("error");
		assertThat(engine.status().error()).contains("음성 인식 엔진이 없습니다");

		assertThatThrownBy(() -> engine.transcribe(new byte[3200], "ko")).isInstanceOf(SttException.class);

		engine.stop();
		assertThat(engine.status().state()).isEqualTo("stopped");
		assertThat(engine.status().error()).isNull();
	}

	@Test
	@DisplayName("남은 엔진 정리: 적어 둔 번호의 프로세스가 엔진이 아니면 건드리지 않고 기록만 지운다")
	void killLeftover_다른_프로그램은_그대로() throws Exception {
		Path data = dir.resolve("data");
		Files.createDirectories(data);
		Path pidFile = data.resolve("stt-engine.pid");
		// 이 테스트를 돌리는 프로세스의 번호를 적어 둔다. 엔진이 아니므로 꺼지면 안 된다.
		Files.writeString(pidFile, String.valueOf(ProcessHandle.current().pid()));
		SttEngine engine = new SttEngine(dir.toString(), data.toString(), new EventHub());

		engine.killLeftover();

		assertThat(ProcessHandle.current().isAlive()).isTrue();
		assertThat(pidFile).doesNotExist();

		Files.writeString(pidFile, "숫자가 아님");
		engine.killLeftover();
		assertThat(engine.status().state()).isEqualTo("stopped");
	}
}
