package io.github.kchmin.onebyone.attachment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AttachmentNameTest {

	@Test
	@DisplayName("받은 파일 이름에서 폴더 부분을 뺀다")
	void cleanName_폴더가_섞인_이름_파일_이름만_남는다() {
		assertThat(AttachmentService.cleanName("C:\\Users\\me\\보고서.pdf")).isEqualTo("보고서.pdf");
		assertThat(AttachmentService.cleanName("../../etc/passwd")).isEqualTo("passwd");
		assertThat(AttachmentService.cleanName("a/b\\c.txt")).isEqualTo("c.txt");
	}

	@Test
	@DisplayName("이름이 없거나 점뿐이면 '파일'로 한다")
	void cleanName_빈_이름_기본_이름() {
		assertThat(AttachmentService.cleanName(null)).isEqualTo("파일");
		assertThat(AttachmentService.cleanName("  ")).isEqualTo("파일");
		assertThat(AttachmentService.cleanName("..")).isEqualTo("파일");
		assertThat(AttachmentService.cleanName("a\u0000b\n.txt")).isEqualTo("ab.txt");
	}

	@Test
	@DisplayName("너무 긴 이름은 확장자를 남기고 자른다")
	void cleanName_긴_이름_확장자를_남긴다() {
		String name = AttachmentService.cleanName("가".repeat(300) + ".pdf");
		assertThat(name).hasSize(200).endsWith(".pdf");
	}

	@Test
	@DisplayName("같은 이름이 있으면 번호를 붙인다")
	void uniqueName_겹치는_이름_번호를_붙인다() {
		assertThat(AttachmentService.uniqueName("a.pdf", Set.of())).isEqualTo("a.pdf");
		assertThat(AttachmentService.uniqueName("a.pdf", Set.of("a.pdf"))).isEqualTo("a (2).pdf");
		assertThat(AttachmentService.uniqueName("a.pdf", Set.of("a.pdf", "a (2).pdf"))).isEqualTo("a (3).pdf");
		assertThat(AttachmentService.uniqueName("README", Set.of("README"))).isEqualTo("README (2)");
	}
}
