package com.yugo.routing.repository;

import com.yugo.routing.model.RouteSegmentBaseline;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface BaselineRepository extends JpaRepository<RouteSegmentBaseline, UUID> {

    @Query("SELECT b FROM RouteSegmentBaseline b WHERE b.sampleCount >= :minSamples")
    List<RouteSegmentBaseline> findAllWithMinSamples(@Param("minSamples") int minSamples);
}