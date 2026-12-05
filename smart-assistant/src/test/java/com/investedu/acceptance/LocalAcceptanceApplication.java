package com.investedu.acceptance;

import com.investedu.smartassistant.SmartAssistantApplication;
import com.investedu.smartassistant.config.AiConfig;
import com.investedu.smartassistant.monitoring.ModelUsageService;
import com.investedu.smartassistant.monitoring.MonitoredChatModel;
import com.investedu.smartassistant.monitoring.MonitoredEmbeddingModel;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import com.investedu.smartassistant.entity.Article;
import com.investedu.smartassistant.entity.User;
import com.investedu.smartassistant.mapper.ArticleMapper;
import com.investedu.smartassistant.mapper.UserMapper;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.elasticsearch.ElasticsearchEmbeddingStore;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Primary;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 仅存在于测试类路径：供浏览器验收真实 HTTP、JWT、H2 和 SSE，禁止用于部署。 */
@SpringBootConfiguration
@EnableAutoConfiguration
@MapperScan("com.investedu.smartassistant.mapper")
@ComponentScan(basePackages = "com.investedu.smartassistant", excludeFilters =
        @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = {AiConfig.class, SmartAssistantApplication.class}))
public class LocalAcceptanceApplication {
    private static final String FIXTURE_TITLE = "本地验收知识片段";
    private static final Embedding VECTOR = Embedding.from(new float[]{1, 0, 0});

    public static void main(String[] args) {
        // 使用命令行参数锁定空库，避免环境变量把验收连接到业务数据库。
        SpringApplication.run(LocalAcceptanceApplication.class,
                "--spring.profiles.active=test", "--server.address=127.0.0.1", "--server.port=8081",
                "--spring.datasource.url=jdbc:h2:mem:market_browser_acceptance;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER",
                "--spring.datasource.driver-class-name=org.h2.Driver", "--spring.datasource.username=sa",
                "--spring.datasource.password=", "--spring.sql.init.mode=always",
                "--spring.sql.init.schema-locations=classpath:schema-test.sql", "--app.data-init.enabled=false",
                "--jwt.secret=local-browser-acceptance-only-no-production-access",
                "--app.ai.local-test-mode=true",
                "--langchain4j.open-ai.chat-model.base-url=http://127.0.0.1:1/v1",
                "--milvus.host=127.0.0.1", "--milvus.port=1",
                "--elasticsearch.host=127.0.0.1", "--elasticsearch.port=1", "--rerank.enabled=false");
    }

    @Bean
    ChatLanguageModel chatLanguageModel(ModelUsageService usage) {
        ChatLanguageModel model = messages -> {
            try {
                String prompt = ((UserMessage) messages.get(0)).singleText();
                return Response.from(AiMessage.from(reply(prompt)));
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("本地验收等待中断", error);
            }
        };
        return new MonitoredChatModel(model, usage);
    }

    private String reply(String prompt) throws InterruptedException {
        if (prompt.startsWith("你是一位专业的投资心理辅导助手")) {
            return "{\"primaryEmotion\":\"平静\",\"emotionScore\":50,\"riskLevel\":0,\"isNegative\":false,\"riskDescription\":\"本地验收固定结果\",\"suggestion\":\"仅用于检查页面交互\",\"improvementSuggestions\":[\"持续学习\"]}";
        }
        if (prompt.startsWith("你是一个金融查询改写助手")) {
            return prompt.contains("__验收金融__") || prompt.contains("__验收重试__")
                    ? "股票与基金的基础知识" : "__CHAT__";
        }
        String current = prompt.contains("当前问题：")
                ? prompt.substring(prompt.lastIndexOf("当前问题：") + 5).split("\n知识库参考：", 2)[0]
                : prompt.substring(prompt.lastIndexOf("user: ") + 6).split("\nassistant: ", 2)[0];
        if (current.contains("__验收失败__")) throw new IllegalStateException("本地模型故障细节不得进入响应");
        if (current.contains("__验收慢速__")) {
            Thread.sleep(12_000);
            return "慢速回复已完成：这段内容只用于停止等待验收。";
        }
        if (current.contains("__验收重试__") && !prompt.contains("上一轮回答")) return "稳赚：这段拒绝稿不能进入页面或历史。";
        String markdown = "## 学习提示\n\n股票与基金的区别可以从**持有对象**和**风险分散**理解。\n\n"
                + "- 股票代表对一家公司的权益。\n- 基金通常按约定投资于一组资产。\n\n"
                + "| 对比 | 股票 | 基金 |\n| --- | --- | --- |\n| 持有对象 | 单家公司 | 一组资产 |\n\n"
                + "先记录 `学习目标`，再核对资料。\n\n> 本回复来自本地验收替身，仅用于检查界面与链路。\n\n"
                + "风险提示：价格波动可能造成亏损，请审慎决策。";
        return markdown + (prompt.contains("【来源约束】") ? "\n\n法规来源：[1]" : "");
    }

    @Bean
    EmbeddingModel embeddingModel(ModelUsageService usage) {
        return new MonitoredEmbeddingModel(segments -> Response.from(segments.stream().map(segment -> VECTOR).toList()), usage);
    }

    @Bean
    @Primary
    @SuppressWarnings("unchecked")
    EmbeddingStore<TextSegment> milvusEmbeddingStore() {
        EmbeddingStore<TextSegment> store = mock(EmbeddingStore.class);
        TextSegment fixture = TextSegment.from("股票代表公司权益；基金通常投资于一组资产。价格波动可能造成亏损。",
                Metadata.from(Map.of("source", "local-acceptance-fixture", "title", FIXTURE_TITLE, "article_id", "1")));
        when(store.search(any())).thenReturn(new EmbeddingSearchResult<>(
                List.of(new EmbeddingMatch<>(1.0, "local-fixture", VECTOR, fixture))));
        return store;
    }

    @Bean
    ElasticsearchEmbeddingStore esEmbeddingStore() {
        return mock(ElasticsearchEmbeddingStore.class);
    }

    @Bean
    ApplicationRunner acceptanceFixture(ArticleMapper mapper, UserMapper users, PasswordEncoder passwords) {
        return args -> {
            Article article = new Article();
            article.setId(1L);
            article.setTitle(FIXTURE_TITLE);
            article.setContent("仅供本地验收，不是真实法规。股票代表公司权益；基金通常投资于一组资产。");
            article.setCategory("基础知识");
            article.setStatus(1);
            article.setReadCount(0);
            article.setPublishedAt(LocalDateTime.now());
            mapper.insert(article);
            // 仅供独立 H2 空库中的后台界面验收，不进入正式应用。
            User admin = new User();
            admin.setUsername("local_acceptance_admin");
            admin.setPassword(passwords.encode("LocalAdminTest2026!"));
            admin.setNickname("本地后台验收");
            admin.setRole("ADMIN");
            admin.setStatus(1);
            admin.setCreatedAt(LocalDateTime.now());
            users.insert(admin);
            System.out.println("本地验收已启动：http://127.0.0.1:8081；H2 空库；模型和检索为本地替身。");
        };
    }
}
