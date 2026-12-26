package com.example.videofeedback.repository;

import com.example.videofeedback.domain.Channel;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChannelRepository extends JpaRepository<Channel, String> {

    @Query("""
            select c from Channel c
            where lower(c.website) = lower(:website) and lower(c.name) = lower(:name)
            """)
    Optional<Channel> findByName(@Param("website") String website, @Param("name") String name);

    List<Channel> findByActiveTrueOrderByWebsiteAscNameAsc();

    List<Channel> findAllByOrderByWebsiteAscNameAsc();
}
