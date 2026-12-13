package io.github.kchmin.onebyone.common;

import java.util.LinkedHashMap;
import java.util.Map;

import io.github.kchmin.onebyone.ai.AiException;
import io.github.kchmin.onebyone.stt.SttException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** 예외를 한 가지 형식({@link ApiError})의 오류 응답으로 바꾼다. */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(NotFoundException.class)
	public ResponseEntity<ApiError> notFound(NotFoundException ex) {
		return respond(HttpStatus.NOT_FOUND, ApiError.of("not_found", ex.getMessage()));
	}

	@ExceptionHandler(BadRequestException.class)
	public ResponseEntity<ApiError> badRequest(BadRequestException ex) {
		return respond(HttpStatus.BAD_REQUEST, ApiError.of("bad_request", ex.getMessage()));
	}

	/** 글쓰기 모델을 부르지 못했다. 이유를 사용자에게 그대로 보여 준다. */
	@ExceptionHandler(AiException.class)
	public ResponseEntity<ApiError> ai(AiException ex) {
		log.warn("글쓰기 모델 호출 실패: {}", ex.getMessage());
		return respond(HttpStatus.BAD_REQUEST, new ApiError("ai_failed", ex.getMessage(), Map.of()));
	}

	/** 음성 인식을 하지 못했다. 이유를 사용자에게 그대로 보여 준다. */
	@ExceptionHandler(SttException.class)
	public ResponseEntity<ApiError> stt(SttException ex) {
		return respond(HttpStatus.BAD_REQUEST, ApiError.of("stt_failed", ex.getMessage()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiError> invalid(MethodArgumentNotValidException ex) {
		Map<String, String> fields = new LinkedHashMap<>();
		ex.getBindingResult().getFieldErrors()
				.forEach(error -> fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
		return respond(HttpStatus.BAD_REQUEST, new ApiError("invalid", "입력한 내용을 확인해 주세요.", fields));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiError> unreadable(HttpMessageNotReadableException ex) {
		return respond(HttpStatus.BAD_REQUEST, ApiError.of("bad_request", "요청 내용을 읽을 수 없습니다."));
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ResponseEntity<ApiError> tooLarge(MaxUploadSizeExceededException ex) {
		return respond(HttpStatus.CONTENT_TOO_LARGE, ApiError.of("too_large", "파일이 너무 큽니다."));
	}

	/**
	 * 그 밖의 오류. 없는 주소나 지원하지 않는 메서드처럼 Spring이 상태 코드를 정해 둔 것은 그 코드로 응답한다.
	 * 예상하지 못한 오류는 자세한 내용을 로그에만 남기고 응답에는 넣지 않는다.
	 */
	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiError> other(Exception ex) {
		if (ex instanceof ErrorResponse known) {
			HttpStatus status = HttpStatus.valueOf(known.getStatusCode().value());
			if (!status.is5xxServerError()) {
				String code = status == HttpStatus.NOT_FOUND ? "not_found" : "bad_request";
				return respond(status, ApiError.of(code, status.getReasonPhrase()));
			}
		}
		log.error("처리하지 못한 오류", ex);
		return respond(HttpStatus.INTERNAL_SERVER_ERROR, ApiError.of("internal", "서버에서 오류가 발생했습니다."));
	}

	private static ResponseEntity<ApiError> respond(HttpStatus status, ApiError body) {
		return ResponseEntity.status(status).body(body);
	}
}
