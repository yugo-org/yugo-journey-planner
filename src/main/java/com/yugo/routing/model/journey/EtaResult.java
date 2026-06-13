package com.yugo.routing.model.journey;


import com.yugo.routing.model.enums.EtaTier;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class EtaResult {
    private int seconds;
    private EtaTier tier;

    /**
     * Journey confidence = worst (highest ordinal) tier across all legs.
     * A journey is only as confident as its least-confident leg.
     */
    public static EtaTier worstOf(EtaTier a, EtaTier b) {
        return a.ordinal() > b.ordinal() ? a : b;
    }
}
