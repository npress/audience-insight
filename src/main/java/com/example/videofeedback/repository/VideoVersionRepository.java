package com.example.videofeedback.repository;

import com.example.videofeedback.domain.VideoVersion;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VideoVersionRepository extends JpaRepository<VideoVersion, Long> {

    @Query("select v from VideoVersion v where v.video.id = :videoId order by v.versionNumber desc")
    List<VideoVersion> findForVideo(@Param("videoId") String videoId);

    @Query("select (count(v) > 0) from VideoVersion v where v.video.id = :videoId and v.versionNumber = :version")
    boolean existsForVersion(@Param("videoId") String videoId, @Param("version") int version);
}
