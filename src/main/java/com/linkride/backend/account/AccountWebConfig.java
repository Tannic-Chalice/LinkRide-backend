package com.linkride.backend.account;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class AccountWebConfig implements WebMvcConfigurer {

    private final AccountAccessInterceptor accountAccessInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(accountAccessInterceptor).addPathPatterns("/api/v1/**");
    }
}
