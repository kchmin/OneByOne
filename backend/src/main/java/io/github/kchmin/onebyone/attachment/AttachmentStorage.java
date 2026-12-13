package io.github.kchmin.onebyone.attachment;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 올린 파일을 서버에 보관한다. 위치는 `데이터 폴더/attachments/{종류}-{id}/`.
 * 디스크의 파일 이름은 서버가 새로 만든다. 받은 파일 이름으로 경로를 만들지 않는다.
 */
@Component
public class AttachmentStorage {

	private static final Logger log = LoggerFactory.getLogger(AttachmentStorage.class);
	/** 확장자는 영문자와 숫자 10자까지만 그대로 붙인다. */
	private static final Pattern EXTENSION = Pattern.compile("\\.([A-Za-z0-9]{1,10})$");

	private final Path root;

	public AttachmentStorage(@Value("${onebyone.data-dir}") String dataDir) {
		this.root = Path.of(dataDir, "attachments").toAbsolutePath().normalize();
	}

	private Path folder(String kind, Integer ownerId) {
		return root.resolve(kind + "-" + ownerId);
	}

	/** 파일을 보관하고 그 경로를 돌려준다. */
	public Path save(String kind, Integer ownerId, String displayName, InputStream content) {
		Matcher matcher = EXTENSION.matcher(displayName);
		String extension = matcher.find() ? "." + matcher.group(1).toLowerCase() : "";
		Path target = folder(kind, ownerId).resolve(UUID.randomUUID() + extension);
		try {
			Files.createDirectories(target.getParent());
			Files.copy(content, target);
			return target;
		} catch (IOException ex) {
			throw new UncheckedIOException("첨부 파일을 저장하지 못했습니다.", ex);
		}
	}

	/** 이 서버가 보관한 파일인지. 기존 앱이 PC의 다른 폴더에 둔 파일은 아니다. */
	public boolean owns(Path file) {
		return file.toAbsolutePath().normalize().startsWith(root);
	}

	/** 이 서버가 보관한 파일만 지운다. 지우지 못해도 오류로 하지 않는다. */
	public void delete(Path file) {
		if (!owns(file)) {
			return;
		}
		try {
			Files.deleteIfExists(file);
		} catch (IOException ex) {
			log.warn("첨부 파일을 지우지 못했습니다: {}", file.getFileName());
		}
	}

	/** 할 일이나 회의 하나의 보관 폴더를 통째로 지운다. */
	public void deleteFolder(String kind, Integer ownerId) {
		Path dir = folder(kind, ownerId);
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (Stream<Path> files = Files.walk(dir)) {
			files.sorted(Comparator.reverseOrder()).forEach(file -> {
				try {
					Files.deleteIfExists(file);
				} catch (IOException ex) {
					log.warn("첨부 파일을 지우지 못했습니다: {}", file.getFileName());
				}
			});
		} catch (IOException ex) {
			log.warn("첨부 폴더를 지우지 못했습니다: {}", dir.getFileName());
		}
	}
}
