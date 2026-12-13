package io.github.kchmin.onebyone.common;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

/**
 * 일부 항목만 담아 보내는 수정 요청.
 * "보내지 않은 항목"(그대로 둔다)과 "null로 보낸 항목"(비운다)을 구분하려고 JSON을 그대로 받는다.
 * 기존 앱의 TaskPatch, EventPatch 등과 같은 쓰임이다.
 */
public final class Patch {

	private final JsonNode node;

	public Patch(JsonNode body) {
		this.node = body != null && body.isObject() ? body : JsonNodeFactory.instance.objectNode();
	}

	/** 항목을 보냈는지 (null로 보낸 것도 포함) */
	public boolean has(String field) {
		return node.has(field);
	}

	/** 보내지 않았거나 null이면 null */
	public JsonNode get(String field) {
		JsonNode value = node.get(field);
		return value == null || value.isNull() ? null : value;
	}

	public String text(String field) {
		JsonNode value = get(field);
		if (value == null) {
			return null;
		}
		if (!value.isString()) {
			throw invalid(field);
		}
		return value.asString();
	}

	/** 빈 글자는 null로 본다. */
	public String textOrNull(String field) {
		String value = text(field);
		return value == null || value.isBlank() ? null : value.trim();
	}

	public Integer integer(String field) {
		JsonNode value = get(field);
		if (value == null) {
			return null;
		}
		if (!value.isIntegralNumber() || !value.canConvertToInt()) {
			throw invalid(field);
		}
		return value.intValue();
	}

	public Double number(String field) {
		JsonNode value = get(field);
		if (value == null) {
			return null;
		}
		if (!value.isNumber() || !Double.isFinite(value.doubleValue())) {
			throw invalid(field);
		}
		return value.doubleValue();
	}

	public Boolean bool(String field) {
		JsonNode value = get(field);
		if (value == null) {
			return null;
		}
		if (!value.isBoolean()) {
			throw invalid(field);
		}
		return value.booleanValue();
	}

	/** YYYY-MM-DD */
	public LocalDate date(String field) {
		String value = textOrNull(field);
		try {
			return value == null ? null : LocalDate.parse(value);
		} catch (DateTimeParseException ex) {
			throw invalid(field);
		}
	}

	/** HH:MM 또는 HH:MM:SS */
	public LocalTime time(String field) {
		String value = textOrNull(field);
		try {
			return value == null ? null : LocalTime.parse(value);
		} catch (DateTimeParseException ex) {
			throw invalid(field);
		}
	}

	/** 2026-12-13T09:00:00.000Z 같은 시각 */
	public Instant instant(String field) {
		String value = textOrNull(field);
		try {
			return value == null ? null : OffsetDateTime.parse(value).toInstant();
		} catch (DateTimeParseException ex) {
			throw invalid(field);
		}
	}

	public static BadRequestException invalid(String field) {
		return new BadRequestException("값이 올바르지 않습니다: " + field);
	}
}
