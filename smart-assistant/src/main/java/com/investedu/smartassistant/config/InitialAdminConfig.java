package com.investedu.smartassistant.config;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.investedu.smartassistant.entity.User;
import com.investedu.smartassistant.mapper.UserMapper;
import com.investedu.smartassistant.service.UserService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

@Configuration
@Profile("prod")
public class InitialAdminConfig {
    @Bean
    CommandLineRunner initialAdmin(Environment env, UserMapper mapper, UserService users) {
        return args -> {
            if (mapper.selectCount(new QueryWrapper<User>().eq("role", "ADMIN").eq("status", 1)) > 0) return;
            String username = env.getProperty("BOOTSTRAP_ADMIN_USERNAME", "");
            String password = env.getProperty("BOOTSTRAP_ADMIN_PASSWORD", "");
            if (username.isBlank() || password.length() < 12)
                throw new IllegalStateException("首次启动需要 BOOTSTRAP_ADMIN_USERNAME 和至少12位的 BOOTSTRAP_ADMIN_PASSWORD");
            if (users.findByUsername(username) != null) throw new IllegalStateException("初始管理员名称已被使用，请指定新的名称");
            User admin = users.register(username, password, "管理员", null);
            admin.setRole("ADMIN");
            mapper.updateById(admin);
        };
    }
}
