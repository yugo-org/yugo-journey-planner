package com.yugo.routing.dto.feign;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class FareResponseDTO {
    private BigDecimal baseFare;
    private BigDecimal finalFare;   // actual fare after discount
    private BigDecimal discountAmount;
    private String currency;
}
