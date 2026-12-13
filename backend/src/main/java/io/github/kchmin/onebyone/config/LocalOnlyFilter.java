package io.github.kchmin.onebyone.config;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 로그인이 없으므로(#7) 이 PC에서 띄운 이 앱의 화면만 서버를 쓸 수 있게 막는다.
 * 서버가 127.0.0.1에서만 접속을 받아도, 사용자가 브라우저로 연 다른 웹사이트는 이 주소로 요청을 보낼 수 있기 때문이다.
 * <ul>
 * <li>요청의 Host가 이 PC를 가리키는 이름이 아니면 거절한다. (다른 도메인이 127.0.0.1을 가리키게 해서 들어오는 것을 막는다)</li>
 * <li>다른 주소의 화면이 보낸 요청(Origin이 다름)은 허용한 주소가 아니면 거절한다.</li>
 * </ul>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LocalOnlyFilter extends OncePerRequestFilter {

	private final List<String> allowedHosts;
	private final List<String> allowedOrigins;

	public LocalOnlyFilter(@Value("${onebyone.allowed-hosts}") List<String> allowedHosts,
			@Value("${onebyone.cors.allowed-origins}") List<String> allowedOrigins) {
		this.allowedHosts = allowedHosts.stream().map(host -> host.strip().toLowerCase(Locale.ROOT)).toList();
		this.allowedOrigins = allowedOrigins.stream().map(String::strip).toList();
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String host = hostOf(request);
		if (!isAllowedHost(host)) {
			reject(response, "이 주소로는 접속할 수 없습니다.");
			return;
		}
		String origin = request.getHeader(HttpHeaders.ORIGIN);
		if (origin != null && !isAllowedOrigin(origin, host)) {
			reject(response, "다른 주소의 화면에서는 쓸 수 없습니다.");
			return;
		}
		chain.doFilter(request, response);
	}

	/** 요청이 향한 곳 (이름과 포트). Host가 없는 요청은 서버가 아는 이름과 포트로 본다. */
	private static String hostOf(HttpServletRequest request) {
		String host = request.getHeader(HttpHeaders.HOST);
		if (host != null && !host.isBlank()) {
			return host.strip();
		}
		int port = request.getServerPort();
		return request.getServerName() + (port == 80 || port == 443 || port <= 0 ? "" : ":" + port);
	}

	private boolean isAllowedHost(String host) {
		return allowedHosts.contains(hostName(host));
	}

	/** 같은 주소(이 서버가 내준 화면)이거나 허용한 주소(개발 서버)인지 */
	private boolean isAllowedOrigin(String origin, String host) {
		if (allowedOrigins.contains(origin)) {
			return true;
		}
		try {
			URI uri = URI.create(origin);
			return uri.getRawAuthority() != null && uri.getRawAuthority().equalsIgnoreCase(host);
		} catch (IllegalArgumentException ex) {
			return false;
		}
	}

	/** "localhost:8080" → "localhost", "[::1]:8080" → "[::1]" */
	static String hostName(String host) {
		String value = host.strip().toLowerCase(Locale.ROOT);
		if (value.startsWith("[")) {
			int end = value.indexOf(']');
			return end < 0 ? value : value.substring(0, end + 1);
		}
		int colon = value.lastIndexOf(':');
		return colon < 0 ? value : value.substring(0, colon);
	}

	private static void reject(HttpServletResponse response, String message) throws IOException {
		response.setStatus(HttpServletResponse.SC_FORBIDDEN);
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.getWriter().write("{\"code\":\"forbidden\",\"message\":\"" + message + "\",\"fields\":{}}");
	}
}
