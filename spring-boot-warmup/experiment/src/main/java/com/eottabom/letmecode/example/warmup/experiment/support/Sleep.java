package com.eottabom.letmecode.example.warmup.experiment.support;

/**
 * 실험 사이의 대기. InterruptedException 을 실험 코드마다 다루지 않으려고 둔다.
 */
public final class Sleep {

	private Sleep() {
	}

	public static void millis(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
	}

}
