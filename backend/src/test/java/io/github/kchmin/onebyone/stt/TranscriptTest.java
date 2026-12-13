package io.github.kchmin.onebyone.stt;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 기대값은 기존 앱의 cleanTranscript, wavFromPcm16과 같다. */
class TranscriptTest {

	@Test
	@DisplayName("여러 줄을 한 줄로 잇고 빈칸을 정리한다")
	void clean_한_줄로() {
		assertThat(Transcript.clean("  안녕하세요.  \r\n\n 회의를   시작하겠습니다. ")).isEqualTo("안녕하세요. 회의를 시작하겠습니다.");
	}

	@Test
	@DisplayName("[음악], (웃음), ♪ 같은 표시는 뺀다")
	void clean_표시() {
		assertThat(Transcript.clean("[음악] 다음 안건은 (웃음) 예산입니다 ♪")).isEqualTo("다음 안건은 예산입니다");
		assertThat(Transcript.clean("[BLANK_AUDIO]")).isEmpty();
	}

	@Test
	@DisplayName("무음 구간에서 생기는 가짜 문장은 뺀다")
	void clean_가짜_문장() {
		assertThat(Transcript.clean("시청해주셔서 감사합니다.")).isEmpty();
		assertThat(Transcript.clean("시청해 주셔서 감사합니다")).isEmpty();
		assertThat(Transcript.clean("구독과 좋아요 부탁드립니다")).isEmpty();
		assertThat(Transcript.clean("다음 영상에서 만나요.")).isEmpty();
		assertThat(Transcript.clean("한글자막 BY 누군가")).isEmpty();
		assertThat(Transcript.clean("자막 제공 및 광고")).isEmpty();
		assertThat(Transcript.clean("MBC 뉴스 김하나입니다")).isEmpty();
		assertThat(Transcript.clean("감사합니다.")).isEmpty();
		assertThat(Transcript.clean("Thank you.")).isEmpty();
		assertThat(Transcript.clean("일정은 그대로 갑니다.\n감사합니다.\n")).isEqualTo("일정은 그대로 갑니다.");
	}

	@Test
	@DisplayName("가짜 문장과 비슷해도 줄 전체가 그 문장이 아니면 남긴다")
	void clean_진짜_문장() {
		assertThat(Transcript.clean("도와주셔서 감사합니다. 다음으로 넘어가죠")).isEqualTo("도와주셔서 감사합니다. 다음으로 넘어가죠");
		assertThat(Transcript.clean("Thank you for coming")).isEqualTo("Thank you for coming");
	}

	@Test
	@DisplayName("글자나 숫자가 하나도 없으면 빈 문자열")
	void clean_글자_없음() {
		assertThat(Transcript.clean("... !?")).isEmpty();
		assertThat(Transcript.clean("")).isEmpty();
		assertThat(Transcript.clean(null)).isEmpty();
		assertThat(Transcript.clean("3")).isEqualTo("3");
	}

	@Test
	@DisplayName("WAV: 머리 44바이트 뒤에 소리가 오고, 짧은 소리는 1.2초까지 무음으로 채운다")
	void wav_모양() {
		byte[] shortPcm = { 1, 2, 3, 4 };
		byte[] wav = Wav.fromPcm16(shortPcm);
		ByteBuffer header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);

		int dataBytes = 19_200 * 2;
		assertThat(wav).hasSize(44 + dataBytes);
		assertThat(new String(wav, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("RIFF");
		assertThat(header.getInt(4)).isEqualTo(36 + dataBytes);
		assertThat(new String(wav, 8, 8, StandardCharsets.US_ASCII)).isEqualTo("WAVEfmt ");
		assertThat(header.getShort(20)).isEqualTo((short) 1);
		assertThat(header.getShort(22)).isEqualTo((short) 1);
		assertThat(header.getInt(24)).isEqualTo(16_000);
		assertThat(header.getInt(28)).isEqualTo(32_000);
		assertThat(header.getShort(34)).isEqualTo((short) 16);
		assertThat(header.getInt(40)).isEqualTo(dataBytes);
		assertThat(wav[44]).isEqualTo((byte) 1);
		assertThat(wav[47]).isEqualTo((byte) 4);
		assertThat(wav[48]).isZero();

		assertThat(Wav.fromPcm16(new byte[100_000])).hasSize(44 + 100_000);
	}
}
