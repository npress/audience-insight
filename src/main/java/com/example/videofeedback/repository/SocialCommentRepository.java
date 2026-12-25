package com.example.videofeedback.repository;

import com.example.videofeedback.domain.CommentAnalysisStatus;
import com.example.videofeedback.domain.SocialComment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SocialCommentRepository extends JpaRepository<SocialComment, Long> {

    boolean existsByPlatformAndCommentId(String platform, String commentId);

    @Query("""
            select c from SocialComment c
            where c.video.id = :videoId and c.analysisStatus = :status
            order by c.ingestedAt asc, c.id asc
            """)
    List<SocialComment> findForAnalysis(@Param("videoId") String videoId,
                                        @Param("status") CommentAnalysisStatus status);

    @Query("""
            select c from SocialComment c
            where c.video.id = :videoId
            order by c.ingestedAt desc, c.id desc
            """)
    List<SocialComment> findForVideo(@Param("videoId") String videoId);

    @Query("""
            select count(c) from SocialComment c
            where c.video.id = :videoId and c.analysisStatus = :status
            """)
    long countForVideo(@Param("videoId") String videoId, @Param("status") CommentAnalysisStatus status);
}
