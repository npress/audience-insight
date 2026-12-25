package com.example.videofeedback.repository;

import com.example.videofeedback.domain.Video;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VideoRepository extends JpaRepository<Video, String> {

    @EntityGraph(attributePaths = "segments")
    @Query("select v from Video v where v.id = :id")
    Optional<Video> findDetailById(@Param("id") String id);

    @EntityGraph(attributePaths = "segments")
    @Query("select v from Video v order by v.createdAt asc")
    List<Video> findAllDetailed();

    @Query("select v.id from Video v order by v.createdAt asc")
    List<String> findAllIds();

    @Query("select v from Video v where v.channel.id = :channelId order by v.createdAt asc")
    List<Video> findByChannelId(@Param("channelId") String channelId);
}
