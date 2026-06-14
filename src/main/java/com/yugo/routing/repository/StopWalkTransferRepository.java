package com.yugo.routing.repository;

import com.yugo.routing.model.StopWalkTransfer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface StopWalkTransferRepository extends JpaRepository<StopWalkTransfer, UUID> {
}
