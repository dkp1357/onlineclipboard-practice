package com.example.onlineclipboard.repository;

import com.example.onlineclipboard.entity.Clip;
import com.example.onlineclipboard.entity.ClipStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ClipRepository extends JpaRepository<Clip, UUID> {

    @Query("""
			select c from Clip c
			where c.code = :code and c.status = :status and c.expiresAt > current_timestamp
			""")
    Optional<Clip> findActiveByCode(@Param("code") String code, @Param("status") ClipStatus status);

    @Query("""
			select c from Clip c
			where c.id = :id and c.status = :status and c.expiresAt > current_timestamp
			""")
    Optional<Clip> findActiveById(@Param("id") UUID id, @Param("status") ClipStatus status);

    @Modifying
    @Query("""
			update Clip c set c.status = :expired
			where c.code = :code and c.status = :active and c.expiresAt <= current_timestamp
			""")
    int expireStaleByCode(@Param("code") String code, @Param("active") ClipStatus active,
                          @Param("expired") ClipStatus expired);

    @Modifying
    @Query("""
			update Clip c set c.status = :expired
			where c.status = :active and c.expiresAt <= current_timestamp
			""")
    int expireAllStale(@Param("active") ClipStatus active, @Param("expired") ClipStatus expired);

    @Modifying
    @Query("""
			update Clip c set c.status = :deleted
			where c.id = :id and c.status = :active
			""")
    int markDeleted(@Param("id") UUID id, @Param("active") ClipStatus active,
                    @Param("deleted") ClipStatus deleted);
}
