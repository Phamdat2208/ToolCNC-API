package com.toolcnc.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class EmailConfig {

    /** Dedicated client so the Brevo timeout does not leak into any other RestClient. */
    @Bean
    public RestClient brevoRestClient(RestClient.Builder builder, BrevoProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.timeoutMs());
        requestFactory.setReadTimeout(properties.timeoutMs());
        return builder.requestFactory(requestFactory).build();
    }
}
