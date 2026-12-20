package com.example.zerotap;

import com.example.zerotap.restorekey.RestoreKeyProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(RestoreKeyProperties.class)
public class ZeroTapSampleApplication {
    public static void main(String[] args) {
        SpringApplication.run(ZeroTapSampleApplication.class, args);
    }
}
