package ai.leadflow.api.integration.kipps;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
public class KippsContactsConfiguration {

    @Bean
    public RestClient.Builder kippsContactsRestClientBuilder() {
        return RestClient.builder();
    }
}