package com.finpilot.wallet.repository;

import com.finpilot.wallet.entity.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    @Query(value = """
            select * from outbox_events
            where published_at is null and dead_lettered_at is null and next_attempt_at <= :now
            order by next_attempt_at, created_at, id
            limit :batchSize
            for update skip locked
            """, nativeQuery = true)
    List<OutboxEvent> lockReadyToPublish(@Param("now") Instant now, @Param("batchSize") int batchSize);
}
