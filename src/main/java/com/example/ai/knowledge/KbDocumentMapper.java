package com.example.ai.knowledge;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface KbDocumentMapper {

    @Insert("INSERT INTO kb_document (base_id, title, filename, file_type, file_size, content_hash, status, enabled, chunk_count, "
            + "error_message, uploaded_by, version, effective_at, expires_at, doc_type, created_at, updated_at) VALUES (#{baseId}, "
            + "#{title}, #{filename}, #{fileType}, #{fileSize}, #{contentHash}, #{status}, #{enabled}, #{chunkCount}, "
            + "#{errorMessage}, #{uploadedBy}, #{version}, #{effectiveAt}, #{expiresAt}, #{docType}, #{createdAt}, #{updatedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(KbDocument doc);

    @Select("SELECT * FROM kb_document WHERE id = #{id}")
    KbDocument findById(Long id);

    @Select("SELECT * FROM kb_document WHERE base_id = #{baseId} AND content_hash = #{contentHash}")
    KbDocument findByHash(@Param("baseId") Long baseId, @Param("contentHash") String contentHash);

    @Select("SELECT * FROM kb_document WHERE base_id = #{baseId} AND title = #{title} ORDER BY id ASC LIMIT 1")
    KbDocument findByTitle(@Param("baseId") Long baseId, @Param("title") String title);

    @Select("<script>"
            + "SELECT * FROM kb_document "
            + "<where>"
            + "<if test='baseId != null'> AND base_id = #{baseId} </if>"
            + "<if test='status != null and status != \"\"'> AND status = #{status} </if>"
            + "<if test='keyword != null and keyword != \"\"'> AND (title LIKE CONCAT('%', #{keyword}, '%') OR filename LIKE CONCAT('%', #{keyword}, '%')) </if>"
            + "</where>"
            + " ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<KbDocument> selectPage(@Param("baseId") Long baseId, @Param("status") String status,
                                @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>"
            + "SELECT COUNT(*) FROM kb_document "
            + "<where>"
            + "<if test='baseId != null'> AND base_id = #{baseId} </if>"
            + "<if test='status != null and status != \"\"'> AND status = #{status} </if>"
            + "<if test='keyword != null and keyword != \"\"'> AND (title LIKE CONCAT('%', #{keyword}, '%') OR filename LIKE CONCAT('%', #{keyword}, '%')) </if>"
            + "</where>"
            + "</script>")
    long countPage(@Param("baseId") Long baseId, @Param("status") String status, @Param("keyword") String keyword);

    @Select("SELECT * FROM kb_document WHERE enabled = TRUE AND status = 'PUBLISHED' ORDER BY id ASC")
    List<KbDocument> findPublished();

    @Select("SELECT COUNT(*) FROM kb_document")
    long countAll();

    @Select("SELECT COUNT(*) FROM kb_document WHERE status = #{status}")
    long countByStatus(String status);

    @Select("SELECT COUNT(*) FROM kb_document WHERE enabled = TRUE AND status = 'PUBLISHED'")
    long countPublished();

    @Select("SELECT id FROM kb_document WHERE base_id = #{baseId} AND enabled = TRUE AND status = 'PUBLISHED' ORDER BY id ASC")
    List<Long> findPublishedIdsByBaseId(Long baseId);

    @Update("UPDATE kb_document SET status = #{status}, chunk_count = #{chunkCount}, error_message = #{errorMessage}, updated_at = #{updatedAt} WHERE id = #{id}")
    int updateStatus(@Param("id") Long id, @Param("status") String status, @Param("chunkCount") int chunkCount,
                     @Param("errorMessage") String errorMessage, @Param("updatedAt") LocalDateTime updatedAt);

    @Update("UPDATE kb_document SET title = #{title}, filename = #{filename}, file_type = #{fileType}, file_size = #{fileSize}, "
            + "status = #{status}, enabled = TRUE, chunk_count = 0, error_message = NULL, uploaded_by = #{uploadedBy}, "
            + "version = #{version}, effective_at = #{effectiveAt}, expires_at = #{expiresAt}, doc_type = #{docType}, updated_at = #{updatedAt} "
            + "WHERE id = #{id}")
    int updateForReprocess(@Param("id") Long id, @Param("title") String title, @Param("filename") String filename,
                           @Param("fileType") String fileType, @Param("fileSize") long fileSize, @Param("status") String status,
                           @Param("uploadedBy") Long uploadedBy, @Param("version") String version,
                           @Param("effectiveAt") LocalDate effectiveAt, @Param("expiresAt") LocalDate expiresAt,
                           @Param("docType") String docType, @Param("updatedAt") LocalDateTime updatedAt);

    @Update("UPDATE kb_document SET title = #{title}, version = #{version}, effective_at = #{effectiveAt}, expires_at = #{expiresAt}, "
            + "doc_type = #{docType}, updated_at = #{updatedAt} WHERE id = #{id}")
    int updateMeta(@Param("id") Long id, @Param("title") String title, @Param("version") String version,
                   @Param("effectiveAt") LocalDate effectiveAt, @Param("expiresAt") LocalDate expiresAt,
                   @Param("docType") String docType, @Param("updatedAt") LocalDateTime updatedAt);

    @Update("UPDATE kb_document SET enabled = #{enabled}, updated_at = #{updatedAt} WHERE id = #{id}")
    int updateEnabled(@Param("id") Long id, @Param("enabled") boolean enabled, @Param("updatedAt") LocalDateTime updatedAt);

    @Update("UPDATE kb_document SET content_hash = #{contentHash}, updated_at = #{updatedAt} WHERE id = #{id}")
    int updateHash(@Param("id") Long id, @Param("contentHash") String contentHash, @Param("updatedAt") LocalDateTime updatedAt);

    @Delete("DELETE FROM kb_document WHERE id = #{id}")
    int deleteById(Long id);
}
