package com.example.videofeedback.repository;

import com.example.videofeedback.domain.ChangeLogEntry;
import com.example.videofeedback.domain.ChangeStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChangeLogRepository extends JpaRepository<ChangeLogEntry, Long> {

    @Query("""
            select c from ChangeLogEntry c
            where c.changeHash = :hash and c.status in :statuses
            order by c.id asc
            """)
    List<ChangeLogEntry> findKnownByHash(@Param("hash") String hash,
                                         @Param("statuses") Collection<ChangeStatus> statuses);

    @Query("""
            select c from ChangeLogEntry c
            where c.video.id = :videoId and c.status = :status
            order by c.createdAt asc, c.id asc
            """)
    List<ChangeLogEntry> findForVideoByStatus(@Param("videoId") String videoId,
                                              @Param("status") ChangeStatus status);

    @Query("""
            select c from ChangeLogEntry c
            where c.video.id = :videoId
            order by c.createdAt desc, c.id desc
            """)
    List<ChangeLogEntry> findForVideo(@Param("videoId") String videoId);

    @Query("select distinct c.video.id from ChangeLogEntry c where c.status = :status")
    List<String> findVideoIdsByStatus(@Param("status") ChangeStatus status);

    @Query("select count(c) from ChangeLogEntry c where c.video.id = :videoId and c.status = :status")
    long countForVideoByStatus(@Param("videoId") String videoId, @Param("status") ChangeStatus status);
}
