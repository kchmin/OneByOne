package io.github.kchmin.onebyone.config;

import java.io.IOException;
import java.time.Duration;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * 화면(프론트엔드 빌드 결과)을 이 서버가 함께 내준다. 빌드 결과는 scripts/build.ps1이 jar의 static 폴더에 넣는다.
 * 화면의 주소(/meetings/12 등)는 화면이 직접 처리하므로, 파일이 없는 주소에는 index.html을 내준다.
 */
@Configuration
public class SpaConfig implements WebMvcConfigurer {

	private static final String STATIC = "classpath:/static/";

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		// 빌드할 때 이름에 내용의 해시가 붙는 파일은 오래 담아 둬도 된다.
		registry.addResourceHandler("/assets/**").addResourceLocations(STATIC + "assets/")
				.setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
		// 그 밖의 파일과 index.html은 매번 새것인지 확인하게 한다.
		registry.addResourceHandler("/**").addResourceLocations(STATIC).setCacheControl(CacheControl.noCache())
				.resourceChain(true).addResolver(new PathResourceResolver() {
					@Override
					protected Resource getResource(String resourcePath, Resource location) throws IOException {
						Resource found = super.getResource(resourcePath, location);
						if (found != null) {
							return found;
						}
						// API 주소와 파일 이름처럼 보이는 주소는 없으면 없다고 답한다.
						if (resourcePath.startsWith("api/") || resourcePath.equals("api") || resourcePath.contains(".")) {
							return null;
						}
						Resource index = location.createRelative("index.html");
						return index.isReadable() ? index : null;
					}
				});
	}
}
