package com.relay.system;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class RelaySystemApplication {
    public static void main(String[] args) {
        SpringApplication.run(RelaySystemApplication.class, args);
    }
}
