package io.github.kchmin.onebyone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import io.github.kchmin.onebyone.settings.LegacyConfig;

@SpringBootApplication
@EnableScheduling
public class OnebyoneApplication {

	public static void main(String[] args) {
		SpringApplication app = new SpringApplication(OnebyoneApplication.class);
		// DB 접속 정보를 환경 변수로 주지 않으면 기존 앱(WorkLog)의 설정에서 읽는다.
		app.setDefaultProperties(LegacyConfig.datasourceDefaults(LegacyConfig.defaultPath().orElse(null)));
		app.run(args);
	}

}
