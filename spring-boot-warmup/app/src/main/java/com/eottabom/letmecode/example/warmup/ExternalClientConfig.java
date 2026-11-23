package com.eottabom.letmecode.example.warmup;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

// /external 이 부르는 다른 서비스 클라이언트. 컨트롤러와 DIRECT Warm-up 이 같은 빈을 써야 실제 요청이 쓰는 연결이 미리 준비된다.
@Configuration(proxyBeanMethods = false)
class ExternalClientConfig {

	@Bean
	RestClient externalClient(RestClient.Builder restClientBuilder, AppProperties properties) {
		return restClientBuilder.baseUrl(properties.stubUrl()).build();
	}

}
