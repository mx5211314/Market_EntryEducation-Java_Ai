package com.investedu.smartassistant.service;

import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.data.segment.TextSegment;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ResponseValidator {

    private final ChatLanguageModel chatLanguageModel;
    private final AnswerSourceService sourceService;

    public ResponseValidator(ChatLanguageModel chatLanguageModel, AnswerSourceService sourceService) {
        this.chatLanguageModel = chatLanguageModel;
        this.sourceService = sourceService;
    }

    // 高风险词拦截
    private static final Set<String> BLOCKED_WORDS = Set.of(
            "保本", "稳赚", "内幕消息", "必涨", "无风险", "零风险"
    );

    // 法规编号模式：《XXX》第XX条
    private static final Pattern RULE_PATTERN = Pattern.compile("《[^》]+》第[\\d一二三四五六七八九十百]+条");
    private static final Pattern TITLE_PATTERN = Pattern.compile("《([^》]+)》");
    private static final Pattern CLAUSE_PATTERN = Pattern.compile("第[\\d一二三四五六七八九十百千零〇两]+条");
    private static final Pattern RISK_FIELD = Pattern.compile("(?m)^\\h*(?:#{1,6}\\h*)?风险提示\\h*[：:]\\h*([^\\r\\n]+)");
    private static final Pattern SOURCE_FIELD = Pattern.compile(
            "(?ms)^\\h*(?:#{1,6}\\h*)?(?:\\*\\*)?法规来源\\h*(?:\\*\\*)?\\h*[：:]\\h*(?:\\*\\*)?\\h*(.*)\\z");
    private static final Pattern SOURCE_ID = Pattern.compile("\\[([1-9][0-9]*)\\]");
    private static final String NO_SOURCE = "本次未检索到可核验的法规来源，仅供学习参考。";

    public String generateWithValidation(String prompt, int maxRetries) {
        return generateWithValidation(prompt, maxRetries, List.of());
    }

    /**
     * 生成回复，并进行合规校验，若失败则自动重试
     */
    public String generateWithValidation(String prompt, int maxRetries, List<TextSegment> evidence) {
        List<TextSegment> segments = evidence == null ? List.of() : evidence;
        List<Map<String, Object>> sources = sourceService.extract(segments);
        StringBuilder rules = new StringBuilder(prompt)
                .append("\n\n【来源约束】回答末尾单独写“风险提示：具体风险内容”和“法规来源：来源编号”。")
                .append("来源编号只可用下列 [1]、[2] 等格式；法规名和条款必须出现在所引用资料中，不得凭记忆补写。\n");
        for (int i = 0; i < sources.size(); i++) {
            rules.append('[').append(i + 1).append("] ").append(sourceLabel(sources.get(i))).append('\n');
        }
        if (sources.isEmpty()) rules.append("没有可引用资料。法规来源必须写：").append(NO_SOURCE);
        String basePrompt = rules.toString();
        String currentPrompt = basePrompt;
        for (int i = 0; i <= maxRetries; i++) {
            String response = chatLanguageModel.generate(currentPrompt);

            // 1. 检查高风险词
            if (response == null || response.isBlank() || containsBlockedWords(response)) {
                currentPrompt = basePrompt + "\n\n【重要】上一轮回答包含不适当表述（如“保本”“稳赚”），请严格按照金融合规要求，使用客观、审慎的语言重新回答。";
                continue;
            }

            // 来源编号由服务端映射到检索元数据；模型不能自行编造法规名称或条款。
            String validated = validateSources(response, segments, sources);
            if (validated == null) {
                currentPrompt = basePrompt + "\n\n【重要】上一轮回答的风险内容或引用未通过校验。请写出具体风险，只引用本次资料编号，删除无对应资料的法规与条款。";
                continue;
            }

            return validated;
        }
        // 兜底回复
        return "暂时无法生成通过校验的回答，请稍后重试。\n\n风险提示：投资可能亏损，请审慎决策。\n法规来源：本次未形成可核验的引用。";
    }

    private String validateSources(String response, List<TextSegment> segments, List<Map<String, Object>> sources) {
        Matcher risk = RISK_FIELD.matcher(response.replace("**", ""));
        Matcher source = SOURCE_FIELD.matcher(response);
        if (!risk.find() || risk.group(1).isBlank() || !source.find()) return null;
        String sourceText = source.group(1).replace("**", "").trim();
        String body = response.substring(0, source.start()).stripTrailing();
        if (sources.isEmpty()) {
            if (!Set.of(NO_SOURCE, "本次未检索到相关资料。", "本次未形成可核验的引用。").contains(sourceText)
                    || TITLE_PATTERN.matcher(body).find() || CLAUSE_PATTERN.matcher(body).find()) return null;
            return body + "\n\n法规来源：" + NO_SOURCE;
        }
        if (!sourceText.matches("(?:\\[[1-9][0-9]*\\][\\s、,，;；]*)+[。.]?")) return null;
        Set<Integer> cited = new LinkedHashSet<>();
        Matcher ids = SOURCE_ID.matcher(sourceText);
        while (ids.find()) {
            try {
                int index = Integer.parseInt(ids.group(1)) - 1;
                if (index < 0 || index >= sources.size()) return null;
                cited.add(index);
            } catch (NumberFormatException error) {
                return null;
            }
        }
        // 一份资料的名称和另一份资料的条款不能拼成新的引用。
        List<TextSegment> citedSegments = segments.stream().filter(segment -> segment != null
                && sourceService.extract(List.of(segment)).stream().anyMatch(item ->
                cited.stream().anyMatch(index -> sources.get(index).equals(item)))).toList();
        Matcher titles = TITLE_PATTERN.matcher(body);
        while (titles.find()) {
            String title = titles.group(1);
            if (citedSegments.stream().noneMatch(segment -> supportsTitle(segment, title))) return null;
        }
        Matcher clauses = CLAUSE_PATTERN.matcher(body);
        while (clauses.find()) {
            String clause = clauses.group();
            if (citedSegments.stream().noneMatch(segment -> normalized(segment.text()).contains(normalized(clause))
                    || normalized(text(segment.metadata().toMap().get("rule_id"))).contains(normalized(clause)))) return null;
        }
        Matcher rules = RULE_PATTERN.matcher(body);
        while (rules.find()) {
            String rule = rules.group();
            String title = rule.substring(1, rule.indexOf('》'));
            String clause = rule.substring(rule.indexOf('》') + 1);
            if (citedSegments.stream().noneMatch(segment -> supportsTitle(segment, title)
                    && (normalized(segment.text()).contains(normalized(clause))
                    || normalized(text(segment.metadata().toMap().get("rule_id"))).contains(normalized(clause))))) return null;
        }
        Matcher bodyIds = SOURCE_ID.matcher(body);
        while (bodyIds.find()) {
            if (cited.stream().noneMatch(index -> Integer.toString(index + 1).equals(bodyIds.group(1)))) return null;
        }
        return body + "\n\n法规来源：" + cited.stream()
                .map(index -> "[" + (index + 1) + "] " + sourceLabel(sources.get(index)))
                .collect(java.util.stream.Collectors.joining("；"));
    }

    private boolean supportsTitle(TextSegment segment, String title) {
        Map<String, Object> metadata = segment.metadata().toMap();
        String name = normalized(title);
        return normalized(segment.text()).contains("《" + name + "》")
                || normalized(text(metadata.get("title"))).replace("《", "").replace("》", "").equals(name)
                || normalized(text(metadata.get("source"))).replaceFirst("\\.[A-Za-z0-9]+$", "")
                .replace("《", "").replace("》", "").equals(name)
                || normalized(text(metadata.get("rule_id"))).contains("《" + name + "》");
    }

    private String sourceLabel(Map<String, Object> source) {
        String title = text(source.get("title"));
        if (title.isBlank()) title = text(source.get("source"));
        if (title.isBlank()) title = "文章 " + text(source.get("articleId"));
        String rule = text(source.get("ruleId"));
        return title + (rule.isBlank() ? "" : "（" + rule + "）");
    }

    private String text(Object value) {
        return value == null ? "" : value.toString();
    }

    private String normalized(String value) {
        return value.replaceAll("\\s+", "");
    }

    // 检查高风险词
    private boolean containsBlockedWords(String response) {
        for (String word : BLOCKED_WORDS) {
            if (response.contains(word)) return true;
        }
        return false;
    }

    // 提取法规编号（可对外暴露，供监控使用）
    public static String extractRuleIds(String response) {
        Matcher matcher = RULE_PATTERN.matcher(response);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(matcher.group());
        }
        return sb.toString();
    }
}
