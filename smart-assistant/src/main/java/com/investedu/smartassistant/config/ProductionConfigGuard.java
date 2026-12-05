package com.investedu.smartassistant.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.context.EnvironmentAware;
import org.springframework.stereotype.Component;
import java.net.URI;

@Component
@Profile("prod")
public class ProductionConfigGuard implements BeanFactoryPostProcessor, EnvironmentAware {
    private Environment env;
    @Override
    public void setEnvironment(Environment environment) { this.env = environment; }
    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) { validate(env); }

    public static void validate(Environment env) {
        for (String name : new String[]{"spring.datasource.password", "jwt.secret",
                "langchain4j.open-ai.chat-model.api-key", "langchain4j.open-ai.chat-model.model-name", "app.frontend-url"}) {
            String value = env.getProperty(name, "");
            if (value.isBlank() || value.startsWith("your-") || value.startsWith("test-") || value.contains("CHANGE_ME"))
                throw new IllegalStateException("生产配置未完成：" + name);
        }
        if (env.getProperty("jwt.secret", "").length() < 64) throw new IllegalStateException("生产 JWT_SECRET 至少需要64个字符");
        URI frontend;
        try { frontend = URI.create(env.getProperty("app.frontend-url", "")); }
        catch (IllegalArgumentException error) { throw new IllegalStateException("FRONTEND_URL 需要有效地址"); }
        if (frontend.getHost() == null || frontend.getRawQuery() != null || frontend.getFragment() != null
                || frontend.getUserInfo() != null || !(frontend.getPath().isEmpty() || frontend.getPath().equals("/")))
            throw new IllegalStateException("FRONTEND_URL 只能包含协议、域名及可选端口");
        boolean local = "localhost".equals(frontend.getHost()) || "127.0.0.1".equals(frontend.getHost());
        if (!"https".equals(frontend.getScheme()) && !(local && "http".equals(frontend.getScheme())))
            throw new IllegalStateException("公网 FRONTEND_URL 必须使用 HTTPS");
        if (env.getProperty("app.ai.local-test-mode", Boolean.class, false))
            throw new IllegalStateException("生产环境不能使用本地测试模式");
    }
}
