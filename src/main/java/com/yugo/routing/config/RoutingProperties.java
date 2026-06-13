package com.yugo.routing.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "yugo.routing")
public class RoutingProperties {

    private int maxTransfers = 2;
    private int maxResults = 5;
    private Walk walk = new Walk();
    private Transfer transfer = new Transfer();
    private Default default_ = new Default();
    private Peak peak = new Peak();

    @Data
    public static class Walk {
        private double speedMps = 1.2;
    }

    @Data
    public static class Transfer {
        private int penaltySeconds = 300;
    }

    @Data
    public static class Default {
        private double speedKmh = 15.0;
    }

    @Data
    public static class Peak {
        private int morningStart = 7;
        private int morningEnd = 10;
        private int eveningStart = 17;
        private int eveningEnd = 20;
    }

    // Convenience getter so plan code compiles — props.getDefault().getSpeedKmh()
    public Default getDefault() {
        return default_;
    }
}