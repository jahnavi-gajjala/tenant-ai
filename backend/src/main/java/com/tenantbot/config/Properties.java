package com.tenantbot.config;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
@Configuration
@EnableConfigurationProperties({Properties.Ai.class, Properties.Rag.class})
public class Properties {
 @ConfigurationProperties("ai")
 public record Ai(String baseUrl, String apiKey, String chatModel, String embeddingModel) {}
 @ConfigurationProperties("rag")
 public record Rag(double minSimilarity, int topK) {}
}
