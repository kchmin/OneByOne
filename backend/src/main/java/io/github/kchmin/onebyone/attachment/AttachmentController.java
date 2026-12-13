package io.github.kchmin.onebyone.attachment;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 첨부 파일 API. 기존 앱의 listAttachments, addAttachments, openAttachment, deleteAttachment를 대신한다.
 * 기존 앱은 PC의 파일을 골라 복사했지만, 웹에서는 올리고 내려받는다.
 */
@RestController
@RequestMapping("/api/attachments")
public class AttachmentController {

	/** 브라우저 안에서 바로 열어 보여도 되는 형식. 그 밖의 파일은 늘 내려받게 한다. */
	private static final Set<String> INLINE_TYPES = Set.of("application/pdf", "image/png", "image/jpeg", "image/gif",
			"image/webp", "text/plain");

	/** 글 파일이 UTF-8인지 볼 때 읽는 앞부분의 크기 */
	private static final int TEXT_CHECK_BYTES = 64 * 1024;

	private final AttachmentService service;

	public AttachmentController(AttachmentService service) {
		this.service = service;
	}

	@GetMapping
	public List<AttachmentResponse> list(@RequestParam String kind, @RequestParam Integer id) {
		return service.list(kind, id);
	}

	/** 파일을 올려 붙이고, 붙은 뒤의 전체 목록을 돌려준다. */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public List<AttachmentResponse> add(@RequestParam String kind, @RequestParam Integer id,
			@RequestParam("files") List<MultipartFile> files) {
		return service.add(kind, id, files);
	}

	/**
	 * 파일 내용. 기본은 내려받기이고, open=true이면 브라우저에서 열 수 있는 형식에 한해 바로 보여 준다.
	 */
	@GetMapping("/{id}/file")
	public ResponseEntity<Resource> file(@PathVariable Integer id,
			@RequestParam(defaultValue = "false") boolean open) throws IOException {
		AttachmentService.Download download = service.download(id);
		String type = Files.probeContentType(download.path());
		boolean isInline = open && type != null && INLINE_TYPES.contains(type);
		ContentDisposition disposition = (isInline ? ContentDisposition.inline() : ContentDisposition.attachment())
				.filename(download.name(), StandardCharsets.UTF_8).build();
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
				.header("X-Content-Type-Options", "nosniff")
				.contentType(isInline ? inlineType(type, download) : MediaType.APPLICATION_OCTET_STREAM)
				.contentLength(download.size())
				.body(new FileSystemResource(download.path()));
	}

	/**
	 * 글 파일은 UTF-8로 읽히면 그렇게 알려 준다. 알려 주지 않으면 브라우저가 한글을 다른 글자로 보여 줄 수 있다.
	 * UTF-8이 아니면 브라우저가 알아서 고르게 둔다.
	 */
	private static MediaType inlineType(String type, AttachmentService.Download download) throws IOException {
		MediaType mediaType = MediaType.parseMediaType(type);
		if (!MediaType.TEXT_PLAIN.equalsTypeAndSubtype(mediaType)) {
			return mediaType;
		}
		byte[] head;
		try (InputStream in = Files.newInputStream(download.path())) {
			head = in.readNBytes(TEXT_CHECK_BYTES);
		}
		CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder();
		// 읽은 부분이 글자 중간에서 끊겼을 수 있으므로 끝은 따지지 않는다.
		boolean isUtf8 = !decoder.decode(ByteBuffer.wrap(head), CharBuffer.allocate(head.length + 1), false).isError();
		return isUtf8 ? new MediaType(mediaType, StandardCharsets.UTF_8) : mediaType;
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Integer id) {
		service.delete(id);
	}
}
