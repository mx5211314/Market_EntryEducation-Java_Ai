package com.investedu.smartassistant.production;

import com.investedu.smartassistant.config.ProductionConfigGuard;
import com.investedu.smartassistant.controller.FileUploadController;
import com.investedu.smartassistant.entity.User;
import com.investedu.smartassistant.filter.RequestProtectionFilter;
import com.investedu.smartassistant.service.DocumentProcessor;
import com.investedu.smartassistant.web.ApiExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class ProductionReadinessTests {
    @TempDir Path uploads;
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private MockEnvironment config() {
        return new MockEnvironment().withProperty("spring.datasource.password", "local-database-secret")
                .withProperty("jwt.secret", "a".repeat(64)).withProperty("langchain4j.open-ai.chat-model.api-key", "local-api-value")
                .withProperty("langchain4j.open-ai.chat-model.model-name", "configured-model")
                .withProperty("app.frontend-url", "https://study.example.com");
    }

    @Test void productionRequiresRealConfigurationAndHttps() {
        assertDoesNotThrow(() -> ProductionConfigGuard.validate(config()));
        for (var entry : Map.of("jwt.secret", "short", "spring.datasource.password", "CHANGE_ME",
                "app.frontend-url", "http://example.com", "app.ai.local-test-mode", "true",
                "langchain4j.open-ai.chat-model.api-key", "").entrySet()) {
            assertThrows(IllegalStateException.class, () -> ProductionConfigGuard.validate(config().withProperty(entry.getKey(), entry.getValue())));
        }
        assertDoesNotThrow(() -> ProductionConfigGuard.validate(config().withProperty("app.frontend-url", "http://127.0.0.1:8080")));
    }

    @Test void productionGuardRunsDuringSpringBootstrapBeforeClientBeans() {
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.setEnvironment(config());
            context.getEnvironment().setActiveProfiles("prod");
            context.register(ProductionConfigGuard.class);
            assertDoesNotThrow(context::refresh);
        }
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.setEnvironment(config().withProperty("jwt.secret", ""));
            context.getEnvironment().setActiveProfiles("prod");
            context.register(ProductionConfigGuard.class);
            var error = assertThrows(IllegalStateException.class, context::refresh);
            assertTrue(error.getMessage().contains("jwt.secret"));
        }
    }

    @Test void uploadRejectsDisguisedImagesAndDoesNotWriteThem() throws Exception {
        var controller = new FileUploadController();
        ReflectionTestUtils.setField(controller, "uploadDir", uploads.toString());
        var result = controller.upload(new MockMultipartFile("file", "picture.png", "image/png", "<script>bad</script>".getBytes()), false);
        assertEquals(1, result.get("errno"));
        try (var paths = Files.list(uploads)) { assertEquals(0, paths.count()); }
    }

    @Test void uploadsAreReencodedAndCoverKeepsSixteenByNine() throws Exception {
        var controller = new FileUploadController();
        ReflectionTestUtils.setField(controller, "uploadDir", uploads.toString());
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 80, BufferedImage.TYPE_INT_ARGB), "png", bytes);
        var result = controller.upload(new MockMultipartFile("file", "cover.png", "image/png", bytes.toByteArray()), true);
        assertEquals(0, result.get("errno"));
        String url = (String) ((Map<?, ?>) result.get("data")).get("url");
        var image = ImageIO.read(uploads.resolve(url.substring("/uploads/".length())).toFile());
        assertEquals(1200, image.getWidth());
        assertEquals(675, image.getHeight());
    }

    @Test void imageDimensionsAreRejectedBeforeFullDecode() throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", bytes);
        byte[] header = bytes.toByteArray();
        java.nio.ByteBuffer.wrap(header, 16, 8).putInt(12_000).putInt(12_000);
        var controller = new FileUploadController();
        ReflectionTestUtils.setField(controller, "uploadDir", uploads.toString());
        var result = controller.upload(new MockMultipartFile("file", "large.png", "image/png", header), false);
        assertEquals(1, result.get("errno"));
        try (var paths = Files.list(uploads)) { assertEquals(0, paths.count()); }
    }

    @Test void classpathStreamsKeepChineseTextAndSourceMetadata() throws Exception {
        var segments = new DocumentProcessor().loadAndSplit(new ByteArrayInputStream("第一条 投资需要理解波动与损失。".getBytes(StandardCharsets.UTF_8)),
                "规则.txt", Map.of("category", "finance_rules"));
        assertFalse(segments.isEmpty());
        assertTrue(segments.stream().anyMatch(segment -> segment.text().contains("波动与损失")));
    }

    @Test void authRateLimitStopsRepeatedAttemptsWithoutCallingHandler() throws Exception {
        var filter = new RequestProtectionFilter(1, 20, 1);
        var request = new MockHttpServletRequest("POST", "/api/auth/login");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {});
        AtomicBoolean called = new AtomicBoolean();
        response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("POST", "/api/auth/login"), response, (req, res) -> called.set(true));
        assertEquals(429, response.getStatus());
        assertEquals("60", response.getHeader("Retry-After"));
        assertFalse(called.get());
    }

    private void authenticate() {
        User user = new User(); user.setId(42L); user.setStatus(1);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @Test void aiConcurrencyIsHeldUntilAsyncConnectionCompletes() throws Exception {
        authenticate();
        var filter = new RequestProtectionFilter(1, 20, 20);
        var request = new MockHttpServletRequest("POST", "/api/chat/stream");
        request.setAsyncSupported(true);
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> req.startAsync(req, res));
        var rejected = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("POST", "/api/chat/stream"), rejected, (req, res) -> fail("不能进入业务处理"));
        assertEquals(503, rejected.getStatus());
        request.getAsyncContext().complete();
        var accepted = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("POST", "/api/chat/stream"), accepted, (req, res) -> {});
        assertEquals(200, accepted.getStatus());
    }

    @Test void unhandledExceptionsHaveReferenceWithoutInternalText() {
        var response = new ApiExceptionHandler().unexpected(new RuntimeException("private-value-never-return"));
        assertEquals(500, response.getStatusCode().value());
        assertFalse(response.getBody().toString().contains("private-value"));
        assertNotNull(response.getBody().get("errorId"));
        assertEquals(404, new ApiExceptionHandler().status(new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "记录不存在")).getStatusCode().value());
    }
}
