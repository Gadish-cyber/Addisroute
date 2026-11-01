package com.addisroute.api.search;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RouteSearchConfiguration {
    @Bean
    RouteSearchEngine routeSearchEngine() {
        return new RouteSearchEngine();
    }
}
