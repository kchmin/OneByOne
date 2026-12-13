package io.github.kchmin.onebyone.stt;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 화면의 segmenter.test.ts와 같은 경우를 본다. 두 쪽의 규칙이 같아야 한다. */
class SegmenterTest {

	private record Speech(double startMs, double endMs, double seconds, int peak) {
	}

	/** seconds 길이의 소리. amplitude가 0이면 무음 */
	private static float[] tone(double seconds, double amplitude) {
		float[] out = new float[(int) Math.round(seconds * Segmenter.SAMPLE_RATE)];
		for (int i = 0; i < out.length; i++) {
			out[i] = (float) (amplitude * Math.sin((2 * Math.PI * 220 * i) / Segmenter.SAMPLE_RATE));
		}
		return out;
	}

	private final List<Speech> speeches = new ArrayList<>();
	private Segmenter segmenter;

	/** 소리를 차례로 넣는다. 시각은 넣은 샘플 수로 잰다. */
	private void run(float[]... parts) {
		segmenter = new Segmenter(() -> segmenter.samples() * 1000.0 / Segmenter.SAMPLE_RATE, (startMs, endMs, pcm) -> {
			int peak = 0;
			for (int i = 0; i < pcm.length; i += 2) {
				peak = Math.max(peak, (short) ((pcm[i] & 0xff) | (pcm[i + 1] << 8)));
			}
			speeches.add(new Speech(startMs, endMs, pcm.length / 2.0 / Segmenter.SAMPLE_RATE, peak));
		});
		for (float[] part : parts) {
			// 파일을 읽을 때처럼 덩어리로 나눠 넣는다.
			for (int at = 0; at < part.length; at += 1000) {
				int n = Math.min(1000, part.length - at);
				float[] block = new float[n];
				System.arraycopy(part, at, block, 0, n);
				segmenter.push(block, n);
			}
		}
	}

	@Test
	@DisplayName("말이 끝나고 0.6초 조용하면 그 구간을 내보낸다 (앞뒤 조금 포함)")
	void 말_한_구간() {
		run(tone(1, 0), tone(2, 0.3), tone(1, 0));

		assertThat(speeches).hasSize(1);
		Speech speech = speeches.get(0);
		assertThat(speech.startMs()).isBetween(650.0, 1000.0);
		assertThat(speech.endMs()).isBetween(3500.0, 3800.0);
		assertThat(speech.seconds()).isBetween(2.5, 3.2);
		// 16비트 정수로 바뀐다.
		assertThat(speech.peak()).isBetween((int) (0.29 * 0x7fff), (int) (0.3 * 0x7fff) + 1);
	}

	@Test
	@DisplayName("무음이나 아주 짧은 소리는 내보내지 않는다")
	void 말이_아닌_소리() {
		run(tone(5, 0), tone(5, 0.002), tone(1, 0), tone(0.15, 0.3), tone(2, 0));

		assertThat(speeches).isEmpty();
	}

	@Test
	@DisplayName("말과 말 사이가 0.6초 넘게 비면 두 구간으로 나눈다")
	void 두_구간() {
		run(tone(0.5, 0), tone(1.5, 0.3), tone(1, 0), tone(1.5, 0.3), tone(1, 0));

		assertThat(speeches).hasSize(2);
		assertThat(speeches.get(1).startMs()).isGreaterThan(speeches.get(0).endMs());
	}

	@Test
	@DisplayName("크기가 오르내리며 쉬지 않고 이어지는 말은 25초에서 끊는다")
	void 긴_말() {
		List<float[]> parts = new ArrayList<>();
		parts.add(tone(0.5, 0));
		for (int i = 0; i < 100; i++) {
			parts.add(tone(0.3, 0.5));
			parts.add(tone(0.3, 0.02));
		}
		run(parts.toArray(float[][]::new));

		assertThat(speeches).hasSizeGreaterThanOrEqualTo(2);
		assertThat(speeches).allSatisfy(speech -> assertThat(speech.seconds()).isLessThanOrEqualTo(25));
	}

	@Test
	@DisplayName("flush는 말하던 중인 구간을 바로 내보낸다")
	void flush() {
		run(tone(0.5, 0), tone(2, 0.3));
		assertThat(speeches).isEmpty();

		segmenter.flush();
		assertThat(speeches).hasSize(1);
		segmenter.flush();
		assertThat(speeches).hasSize(1);
	}
}
