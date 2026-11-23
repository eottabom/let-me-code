package com.eottabom.letmecode.example.warmup;

import java.lang.management.ManagementFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.context.event.SpringApplicationEvent;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ApplicationContextEvent;

// 시작 과정의 이벤트를 JVM 시작 기준 경과 시간과 함께 남긴다.
// 실험 러너가 로그에서 [timeline] 줄을 찾아 Started, Ready 시점을 읽는다.
class StartupTimeline implements ApplicationListener<ApplicationEvent> {

	private static final Logger log = LoggerFactory.getLogger(StartupTimeline.class);

	@Override
	public void onApplicationEvent(ApplicationEvent event) {
		if (event instanceof AvailabilityChangeEvent<?> availability) {
			print("AvailabilityChangeEvent " + availability.getState().getClass().getSimpleName() + "="
					+ availability.getState());
		}
		else if (event instanceof SpringApplicationEvent || event instanceof ApplicationContextEvent
				|| event instanceof WebServerInitializedEvent) {
			print(event.getClass().getSimpleName());
		}
	}

	private static void print(String message) {
		long uptimeMillis = ManagementFactory.getRuntimeMXBean().getUptime();
		log.info(String.format("[timeline] +%6dms %-24s %s", uptimeMillis, Thread.currentThread().getName(), message));
	}

}
