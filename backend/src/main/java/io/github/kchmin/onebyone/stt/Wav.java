package io.github.kchmin.onebyone.stt;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** 소리 조각(16kHz, 한 채널, 16비트 PCM)을 WAV 파일 모양으로 만든다. */
public final class Wav {

	public static final int SAMPLE_RATE = 16_000;
	/** 너무 짧은 입력은 엔진이 거부하므로 1.2초까지 무음으로 채운다. */
	private static final int MIN_BYTES = (int) Math.round(SAMPLE_RATE * 1.2) * 2;

	private Wav() {
	}

	public static byte[] fromPcm16(byte[] pcm) {
		int length = Math.max(pcm.length, MIN_BYTES);
		ByteBuffer wav = ByteBuffer.allocate(44 + length).order(ByteOrder.LITTLE_ENDIAN);
		wav.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + length);
		wav.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
		wav.putShort((short) 1).putShort((short) 1).putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2);
		wav.putShort((short) 2).putShort((short) 16);
		wav.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(length);
		wav.put(pcm);
		return wav.array();
	}
}
