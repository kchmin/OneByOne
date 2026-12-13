package io.github.kchmin.onebyone.attachment;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import io.github.kchmin.onebyone.common.BadRequestException;
import io.github.kchmin.onebyone.common.NotFoundException;
import io.github.kchmin.onebyone.meeting.MeetingRepository;
import io.github.kchmin.onebyone.task.TaskRepository;

/** 할 일과 회의에 붙이는 파일. 기존 앱의 attachments.ts를 대신한다. */
@Service
public class AttachmentService {

	private static final Set<String> KINDS = Set.of("task", "meeting");
	private static final int MAX_NAME_LENGTH = 200;

	private final AttachmentRepository attachments;
	private final AttachmentStorage storage;
	private final TaskRepository tasks;
	private final MeetingRepository meetings;

	public AttachmentService(AttachmentRepository attachments, AttachmentStorage storage, TaskRepository tasks,
			MeetingRepository meetings) {
		this.attachments = attachments;
		this.storage = storage;
		this.tasks = tasks;
		this.meetings = meetings;
	}

	/** 내려받을 파일 */
	public record Download(String name, Path path, long size) {
	}

	@Transactional(readOnly = true)
	public List<AttachmentResponse> list(String kind, Integer ownerId) {
		checkKind(kind);
		return attachments.findByOwnerKindAndOwnerIdOrderByIdAsc(kind, ownerId).stream().map(AttachmentResponse::of)
				.toList();
	}

	/** 올린 파일들을 붙인다. 같은 이름이 있으면 "이름 (2).pdf"처럼 번호를 붙인다. */
	@Transactional
	public List<AttachmentResponse> add(String kind, Integer ownerId, List<MultipartFile> files) {
		checkOwner(kind, ownerId);
		if (files == null || files.isEmpty()) {
			throw new BadRequestException("붙일 파일이 없습니다.");
		}
		Set<String> names = new HashSet<>();
		attachments.findByOwnerKindAndOwnerIdOrderByIdAsc(kind, ownerId).forEach(file -> names.add(file.getName()));
		for (MultipartFile upload : files) {
			String name = uniqueName(cleanName(upload.getOriginalFilename()), names);
			names.add(name);
			Path saved;
			try (InputStream content = upload.getInputStream()) {
				saved = storage.save(kind, ownerId, name, content);
			} catch (IOException ex) {
				throw new UncheckedIOException("올린 파일을 읽지 못했습니다.", ex);
			}
			Attachment file = new Attachment();
			file.setOwnerKind(kind);
			file.setOwnerId(ownerId);
			file.setName(name);
			file.setPath(saved.toString());
			file.setSize(upload.getSize());
			attachments.save(file);
		}
		return list(kind, ownerId);
	}

	/**
	 * 내려받을 파일을 찾는다. 기존 앱에서 붙인 첨부는 path가 이 PC의 파일 경로인데,
	 * 서버가 같은 PC에서 돌기 때문에 그 경로의 파일을 그대로 읽어 보낸다.
	 */
	@Transactional(readOnly = true)
	public Download download(Integer id) {
		Attachment file = find(id);
		Path path;
		try {
			path = Path.of(file.getPath());
		} catch (InvalidPathException ex) {
			throw new NotFoundException("첨부 파일", id);
		}
		if (!Files.isRegularFile(path)) {
			throw new NotFoundException("첨부 파일", id);
		}
		try {
			return new Download(file.getName(), path, Files.size(path));
		} catch (IOException ex) {
			throw new NotFoundException("첨부 파일", id);
		}
	}

	/**
	 * 첨부를 지운다. 이 서버가 보관한 파일은 함께 지우고,
	 * 기존 앱이 PC의 다른 폴더에 둔 파일은 그대로 둔다(목록에서만 빠진다).
	 */
	@Transactional
	public void delete(Integer id) {
		Attachment file = find(id);
		attachments.delete(file);
		deleteStored(file);
	}

	/** 할 일이나 회의를 지울 때 붙어 있던 파일도 함께 지운다. */
	@Transactional
	public void removeOwner(String kind, Integer ownerId) {
		List<Attachment> files = attachments.findByOwnerKindAndOwnerIdOrderByIdAsc(kind, ownerId);
		attachments.deleteAll(files);
		files.forEach(this::deleteStored);
		storage.deleteFolder(kind, ownerId);
	}

	private void deleteStored(Attachment file) {
		try {
			storage.delete(Path.of(file.getPath()));
		} catch (InvalidPathException ex) {
			// 경로로 쓸 수 없는 값이면 지울 파일도 없다.
		}
	}

	private Attachment find(Integer id) {
		return attachments.findById(id).orElseThrow(() -> new NotFoundException("첨부 파일", id));
	}

	private static void checkKind(String kind) {
		if (!KINDS.contains(kind)) {
			throw new BadRequestException("kind는 task 또는 meeting이어야 합니다.");
		}
	}

	private void checkOwner(String kind, Integer ownerId) {
		checkKind(kind);
		boolean exists = "task".equals(kind) ? tasks.existsById(ownerId) : meetings.existsById(ownerId);
		if (!exists) {
			throw new NotFoundException("task".equals(kind) ? "할 일" : "회의", ownerId);
		}
	}

	/** 받은 파일 이름에서 폴더 부분과 제어 문자를 뺀다. 이 이름은 화면에 보여 주는 데만 쓴다. */
	static String cleanName(String original) {
		String name = original == null ? "" : original;
		name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
		name = name.replaceAll("\\p{Cntrl}", "").trim();
		if (name.isEmpty() || name.equals(".") || name.equals("..")) {
			return "파일";
		}
		if (name.length() > MAX_NAME_LENGTH) {
			int dot = name.lastIndexOf('.');
			String extension = dot > 0 && name.length() - dot <= 11 ? name.substring(dot) : "";
			name = name.substring(0, MAX_NAME_LENGTH - extension.length()) + extension;
		}
		return name;
	}

	/** 이미 있는 이름이면 "이름 (2).pdf"처럼 번호를 붙인다. */
	static String uniqueName(String name, Set<String> taken) {
		if (!taken.contains(name)) {
			return name;
		}
		int dot = name.lastIndexOf('.');
		String stem = dot > 0 ? name.substring(0, dot) : name;
		String extension = dot > 0 ? name.substring(dot) : "";
		for (int n = 2;; n++) {
			String candidate = stem + " (" + n + ")" + extension;
			if (!taken.contains(candidate)) {
				return candidate;
			}
		}
	}
}
