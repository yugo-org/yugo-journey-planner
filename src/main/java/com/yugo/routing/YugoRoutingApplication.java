package com.yugo.routing;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication
@EnableFeignClients
public class YugoRoutingApplication {

    public static void main(String[] args) {
        SpringApplication.run(YugoRoutingApplication.class, args);
    }

}
