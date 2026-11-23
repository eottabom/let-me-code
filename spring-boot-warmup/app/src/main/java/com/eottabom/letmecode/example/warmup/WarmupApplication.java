package com.eottabom.letmecode.example.warmup;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class WarmupApplication {

	public static void main(String[] args) {
		SpringApplication application = new SpringApplication(WarmupApplication.class);
		// 컨텍스트가 만들어지기 전 이벤트까지 받으려면 빈이 아니라 여기서 등록해야 한다.
		application.addListeners(new StartupTimeline());
		application.run(args);
	}

}
