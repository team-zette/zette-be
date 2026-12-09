package com.zette.backend.domain.analysis.config;

import com.zette.backend.domain.analysis.client.AiClientProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({AnalysisProperties.class, AiClientProperties.class})
public class AnalysisConfig {
}
