package io.github.kchmin.onebyone.stt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

/**
 * 소리를 말소리 단위로 잘라 낸다. 기존 앱의 shared/segmenter.ts와 같은 규칙이다
 * (화면의 meeting/segmenter.ts와도 같다. 규칙을 바꾸면 함께 바꾼다).
 * 서버에서는 올린 녹음 파일을 받아 적을 때 쓴다.
 */
public class Segmenter {

	public static final int SAMPLE_RATE = 16000;
	/** 30ms 단위로 음성 여부를 판단한다. */
	private static final int FRAME = 480;

	/** 잘라 낸 말 구간을 받는다. pcm16은 16kHz 한 채널 16비트(리틀 엔디언) */
	@FunctionalInterface
	public interface SpeechHandler {
		void accept(double startMs, double endMs, byte[] pcm16);
	}

	private final DoubleSupplier now;
	private final SpeechHandler onSpeech;

	private float[] frame = new float[FRAME];
	private int fill;
	private ArrayDeque<float[]> preRoll = new ArrayDeque<>();
	private List<float[]> current;
	private double currentStartMs;
	private int voiced;
	private int silence;
	private int run;
	private double noise = 0.003;
	private long samples;

	/**
	 * @param now 지금 시각(ms). 파일을 읽을 때는 읽은 분량으로 잰다.
	 */
	public Segmenter(DoubleSupplier now, SpeechHandler onSpeech) {
		this.now = now;
		this.onSpeech = onSpeech;
	}

	/** 지금까지 받은 샘플 수 */
	public long samples() {
		return samples;
	}

	/** @param block -1~1 사이의 샘플 */
	public void push(float[] block, int length) {
		int offset = 0;
		while (offset < length) {
			int n = Math.min(FRAME - fill, length - offset);
			System.arraycopy(block, offset, frame, fill, n);
			fill += n;
			offset += n;
			if (fill == FRAME) {
				fill = 0;
				samples += FRAME;
				float[] full = frame;
				frame = new float[FRAME];
				handleFrame(full);
			}
		}
	}

	private void handleFrame(float[] full) {
		double sum = 0;
		for (float sample : full) {
			sum += (double) sample * sample;
		}
		double rms = Math.sqrt(sum / full.length);
		boolean isVoice = rms > Math.max(0.01, noise * 3.5);

		if (current == null) {
			if (!isVoice) {
				noise = noise * 0.95 + rms * 0.05;
			}
			preRoll.addLast(full);
			if (preRoll.size() > 10) {
				preRoll.removeFirst();
			}
			run = isVoice ? run + 1 : 0;
			if (run >= 3) {
				current = new ArrayList<>(preRoll);
				preRoll = new ArrayDeque<>();
				currentStartMs = Math.max(0, now.getAsDouble() - (current.size() * FRAME * 1000.0) / SAMPLE_RATE);
				voiced = run;
				silence = 0;
				run = 0;
			}
			return;
		}

		current.add(full);
		// 계속 시끄러운 환경이면 기준을 천천히 올려 한 구간이 끝없이 이어지지 않게 한다.
		noise = noise * 0.999 + rms * 0.001;
		if (isVoice) {
			voiced++;
			silence = 0;
		} else {
			silence++;
		}
		double seconds = (current.size() * (double) FRAME) / SAMPLE_RATE;
		if ((silence >= 20 && seconds >= 1) || (seconds >= 12 && silence >= 7) || seconds >= 25) {
			flush();
		}
	}

	/** 말하던 중인 구간을 바로 내보낸다. */
	public void flush() {
		List<float[]> frames = current;
		current = null;
		preRoll = new ArrayDeque<>();
		run = 0;
		if (frames == null || voiced < 8) {
			return;
		}
		byte[] pcm = new byte[frames.size() * FRAME * 2];
		int o = 0;
		for (float[] f : frames) {
			for (float sample : f) {
				double v = Math.max(-1, Math.min(1, sample));
				int value = (int) (v < 0 ? v * 0x8000 : v * 0x7fff);
				pcm[o++] = (byte) value;
				pcm[o++] = (byte) (value >> 8);
			}
		}
		onSpeech.accept(currentStartMs, Math.max(currentStartMs, now.getAsDouble()), pcm);
	}
}
