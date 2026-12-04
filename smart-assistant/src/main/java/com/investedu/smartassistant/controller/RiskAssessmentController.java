package com.investedu.smartassistant.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.investedu.smartassistant.entity.RiskAssessment;
import com.investedu.smartassistant.service.RiskAssessmentService;
import com.investedu.smartassistant.util.AuthContext;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/user/assessment")
public class RiskAssessmentController {

    private final RiskAssessmentService assessmentService;
    private final AuthContext authContext;

    public RiskAssessmentController(RiskAssessmentService assessmentService, AuthContext authContext) {
        this.assessmentService = assessmentService;
        this.authContext = authContext;
    }

    @GetMapping("/questions")
    public List<Map<String, Object>> questions() {
        return assessmentService.getQuestions();
    }

    @PostMapping("/submit")
    public Map<String, Object> submit(@RequestBody Map<String, Object> body) {
        Long userId = authContext.requireUserId();
        // 适当性办法要求投资者签署风险揭示书后才能出具评估结果
        if (!Boolean.TRUE.equals(body.get("agreed"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先阅读并确认《风险揭示书》");
        }
        List<Integer> answers = new ArrayList<>();
        Object raw = body.get("answers");
        if (!(raw instanceof List<?> list)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "答案必须为整数数组");
        }
        for (Object value : list) {
            // JSON 小数、字符串及超出 int 范围的数字均拒绝，禁止截断或溢出后参与评分。
            if (!(value instanceof Integer answer)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "答案必须为有效范围内的整数");
            }
            answers.add(answer);
        }
        try {
            return assessmentService.submit(userId, answers);
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage(), error);
        }
    }

    @GetMapping("/history")
    public IPage<RiskAssessment> history(@RequestParam(defaultValue = "1") int pageNum,
                                         @RequestParam(defaultValue = "10") int pageSize) {
        return assessmentService.getHistory(authContext.requireUserId(), pageNum, pageSize);
    }

    @GetMapping("/latest")
    public Map<String, Object> latest() {
        RiskAssessment latest = assessmentService.getLatest(authContext.requireUserId());
        if (latest == null) return Map.of("exists", false);
        return assessmentService.describeRecord(latest);
    }
}
